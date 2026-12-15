import json
from time import monotonic, sleep

from maa.agent.agent_server import AgentServer
from maa.context import Context
from maa.custom_action import CustomAction
from utils.logger import logger


@AgentServer.custom_action("CompleteClubLikes")
class CompleteClubLikes(CustomAction):
    """确认爱心变为已点赞后计数，达到设置的翻页上限后换帖继续。"""

    _DEFAULT_LIMIT = 6

    @classmethod
    def _parse_limit(cls, value):
        text = str(value).strip()
        if text == "无限":
            return 0
        try:
            limit = int(text)
        except ValueError:
            return cls._DEFAULT_LIMIT
        return limit if limit >= 0 else cls._DEFAULT_LIMIT

    def run(self, context: Context, argv: CustomAction.RunArg) -> CustomAction.RunResult:
        try:
            param = json.loads(getattr(argv, "custom_action_param", "") or "{}")
        except (ValueError, TypeError):
            param = {}
        if not isinstance(param, dict):
            param = {}
        page_limit = self._parse_limit(param.get("max_page_swipes", self._DEFAULT_LIMIT))
        topic_limit = self._parse_limit(param.get("max_topic_switches", self._DEFAULT_LIMIT))
        page_label = str(page_limit) if page_limit else "无限"
        topic_label = str(topic_limit) if topic_limit else "无限"
        controller = context.tasker.controller
        completed = 0
        switches = 0
        swipes = 0
        failure_reason = "未能读取评论画面"

        def active():
            return not context.tasker.stopping

        def wait(seconds):
            end = monotonic() + seconds
            while active() and monotonic() < end:
                sleep(min(0.1, max(0, end - monotonic())))
            return active()

        def capture():
            if not active() or not controller.post_screencap().wait().succeeded:
                return None
            return controller.cached_image

        def hit(name, image, override=None):
            result = context.run_recognition(name, image, override or {})
            return result if result is not None and result.hit else None

        def report(text, *, failed=False):
            log = logger.warning if failed else logger.info
            log(text)
            if active():
                color = "tomato" if failed else "DeepSkyBlue"
                context.run_action(
                    "club_like_progress",
                    pipeline_override={
                        "club_like_progress": {
                            "focus": {"Node.Action.Starting": f'<font color="{color}">{text}</font>'}
                        }
                    },
                )

        report(f"情报社目标点赞 4 个，每帖翻页上限 {page_label}，换帖上限 {topic_label}")
        # 单项任务超时由运行器统一管理，避免固定的 120 秒提前截断用户设置的查找次数。
        while active() and completed < 4:
            image = capture()
            if image is None:
                break
            switch_topic = False
            target = hit("club_comment_unliked", image)
            if target is not None and target.best_result.box is not None:
                x, y, width, height = target.best_result.box
                if width <= 0 or height <= 0 or not active():
                    failure_reason = "点赞位置无效"
                    break
                if not controller.post_click(x + width // 2, y + height // 2).wait().succeeded:
                    failure_reason = "点赞点击未执行成功"
                    break
                if not wait(0.7):
                    break
                # 只在刚点的爱心区域验证粉色实心状态，不能把同一颗未变色的爱心算两次。
                roi = [max(0, x - 3), max(0, y - 3), width + 6, height + 6]
                confirmed = False
                for _ in range(3):
                    image = capture()
                    if image is None:
                        break
                    if hit("club_comment_liked", image, {"club_comment_liked": {"roi": roi}}):
                        confirmed = True
                        break
                    if not wait(0.35):
                        break
                if not active():
                    break
                if confirmed:
                    completed += 1
                    report(f"情报社点赞已确认：{completed}/4")
                    continue
                logger.warning("爱心状态尚未确认，保留当前进度并更换帖子")
                switch_topic = True

            if not switch_topic and (page_limit == 0 or swipes < page_limit):
                if not active():
                    break
                job = controller.post_swipe(970, 610, 970, 270, 450).wait()
                if not job.succeeded or not wait(0.6):
                    failure_reason = "评论翻页未执行成功"
                    break
                swipes += 1
                report(f"情报社查找未点赞评论：翻页 {swipes}/{page_label}，已完成 {completed}/4")
                continue

            if topic_limit > 0 and switches >= topic_limit:
                failure_reason = f"已达到更换帖子上限 {topic_limit} 次，仍未找到足够的未点赞评论"
                break
            switches += 1
            report(f"情报社更换帖子 {switches}/{topic_label}，保留点赞进度 {completed}/4")
            if not active():
                break
            # 子任务共用命中计数，每次换帖都需要重新获得最多三次寻找下一帖的机会。
            if not context.clear_hit_count("club_like_feed_advance"):
                failure_reason = "无法重置本次换帖的查找次数"
                break
            detail = context.run_task("club_switch_like_topic")
            if detail is None or not detail.status.succeeded or not active():
                failure_reason = "未能打开其他帖子或等待评论区超时"
                break
            swipes = 0

        success = completed == 4 and not context.tasker.stopping
        if not success and not context.tasker.stopping:
            report(f"情报社点赞未完成 {completed}/4：{failure_reason}", failed=True)
        return CustomAction.RunResult(success=success)
