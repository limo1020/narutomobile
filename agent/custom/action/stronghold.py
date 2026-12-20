"""本服要塞。只在场内 OCR 命中后走一步，再把控制交回原来的识别流程。"""

from time import monotonic

import numpy as np
from maa.agent.agent_server import AgentServer
from maa.context import Context
from maa.custom_action import CustomAction
from utils.logger import logger

# 720p 逻辑坐标，与「稳定位移」同一摇杆中心。对角线保持相近的推杆幅度。
_CENTER = (218, 551)
_ROUTES = ((78, 0), (61, -48), (61, 48), (-58, 46), (-58, -46))
_RECHECK = (18, 36, 60)


def _sample(frame):
    """复用本次识别的缓存，避开顶部计分栏、摇杆和技能区。仅保留 48 × 80 个灰度值。"""
    if frame is None or frame.ndim != 3 or frame.shape[2] < 3:
        return None
    h, w = frame.shape[:2]
    if h < 96 or abs(w / h - 16 / 9) > 0.04:
        return None
    dy, dx = h // 96, w // 160
    y, x = (h - 48 * dy) // 2, (w - 80 * dx) // 2
    pixels = frame[y : y + 48 * dy : dy, x : x + 80 * dx : dx, :3].astype(np.int16)
    gray = (pixels[:, :, 0] + 2 * pixels[:, :, 1] + pixels[:, :, 2]) // 4
    # 过场黑屏、纯色画面不下发位移。
    return gray if np.ptp(gray) >= 16 else None


def _moved(previous, current):
    """用大范围背景变化估计位移。亮度整体变化、局部特效和单个角色动画不算通路。"""
    delta = current - previous
    changed = np.abs(delta - int(np.median(delta))) >= 14
    tiles = changed.reshape(4, 12, 8, 10).sum(axis=(1, 3)) >= 30
    # 忽略中心角色，至少 3 个象限各有两个活跃块才视作背景移动。
    tiles[1:3, 3:5] = False
    quadrants = tiles.reshape(2, 2, 2, 4).sum(axis=(1, 3))
    return np.count_nonzero(quadrants >= 2) >= 3


def _notice(text):
    # MAN 将不带 ANSI 的富文本行记入进度日志。
    print(f"<span>要塞 · {text}</span>", flush=True)


class _Patrol:
    def __init__(self, key, now):
        self.key = key
        self.last = now
        self.previous = None
        self.heading = 1
        self.route = 0
        self.preferred = 1
        self.still = self.clear = 0
        self.round = 0
        self.recheck = now + _RECHECK[0]
        self.rest_until = now
        self.report_at = now
        self.misses = 0

    def step(self, sample, now):
        if sample is None:
            self.previous = None
            self.still = self.clear = 0
            self.misses += 1
            self.rest_until = now + min(2, self.misses * 0.5)
            if self.misses == 3 and now >= self.report_at:
                _notice("画面不清晰，等待重新识别")
                self.report_at = now + 20
            return None
        self.misses = 0
        if now >= self.recheck:
            # 已连续在场内行进，仍未看到匹配。松杆一轮让原生流程重新识别，逐次延长间隔。
            self.heading *= -1
            self.round = min(self.round + 1, len(_RECHECK) - 1)
            self.recheck = now + _RECHECK[self.round]
            self.previous = None
            self.route = self.still = self.clear = 0
            _notice("仍未匹配，重新确认场景后换向")
            self.report_at = now + 5
            return None
        if self.previous is not None:
            if _moved(self.previous, sample):
                self.still = 0
                self.clear += 1
                if self.route in (1, 2):
                    self.preferred = self.route
                # 绕过障碍后回到主方向。反向脱困只退一步。
                if self.clear >= 2 or self.route >= 3:
                    self.route = 0
            else:
                self.clear = 0
                self.still += 1
                if self.still % 2 == 0:
                    attempt = self.still // 2
                    if attempt <= 2:
                        self.route = self.preferred if attempt == 1 else 3 - self.preferred
                    else:
                        self.route = 3 + attempt % 2
                    if now >= self.report_at:
                        _notice("行进受阻，尝试绕行" if attempt <= 2 else "多次未见位移，请检查摇杆布局")
                        self.report_at = now + 12
                    if attempt >= 3:
                        self.rest_until = now + min(5, attempt - 1)
                        self.previous = None
                        return None
        self.previous = sample
        dx, dy = _ROUTES[self.route]
        cx, cy = _CENTER
        return {
            "action": "Swipe",
            "begin": [cx, cy, 1, 1],
            "end": [cx + self.heading * dx, cy + dy, 1, 1],
            "duration": 180,
            "end_hold": 780 if self.route == 0 else 460,
            "pre_delay": 0,
            "post_delay": 0,
        }


@AgentServer.custom_action("StrongholdPatrol")
class StrongholdPatrol(CustomAction):
    """同一 Agent 可跨任务复用。离开场内后作废旧方向、静止计数和匹配计时。"""

    _patrol: _Patrol | None = None

    def run(self, context: Context, argv: CustomAction.RunArg) -> CustomAction.RunResult:
        tasker = context.tasker
        if tasker.stopping or argv.node_name != "stronghold_in_stronghold" or not argv.reco_detail.hit:
            return CustomAction.RunResult(success=False)
        try:
            key = (
                argv.task_detail.task_id,
                context.get_hit_count("stronghold_in_map"),
                context.get_hit_count("stronghold_in_match"),
                context.get_hit_count("stronghold_fighting"),
            )
            now = monotonic()
            state = self._patrol
            if state is None or state.key != key or now - state.last > 8:
                self._patrol = _Patrol(key, now)
                # 有效入场后才重置找图次数，防止退回大地图时沿用上一轮的 5 次上限。
                context.clear_hit_count("stronghold_find_stronghold")
                # 首次命中先让匹配、战斗、地图和结算节点复核，下一次场内命中再走。
                return CustomAction.RunResult(success=True)
            state.last = now
            if now < state.rest_until:
                return CustomAction.RunResult(success=True)
            try:
                image = tasker.controller.cached_image
            except RuntimeError:
                image = None
            swipe = state.step(_sample(image), now)
            del image
            if tasker.stopping:
                return CustomAction.RunResult(success=False)
            if swipe is None:
                return CustomAction.RunResult(success=True)
            # 直接调用默认 Swipe 会隐含前后各 200 ms 等待。显式将等待交给外层场景识别。
            result = context.run_action("stronghold_patrol_step", pipeline_override={"stronghold_patrol_step": swipe})
            if result is not None and result.success:
                return CustomAction.RunResult(success=True)
        except Exception as error:
            # 不让异常越过原生回调，也不把失败的手势算作一次有效位移。
            logger.warning(f"要塞行进失败：{type(error).__name__}")
        self._patrol = None
        return CustomAction.RunResult(success=False)
