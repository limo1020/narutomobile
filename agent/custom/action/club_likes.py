import json
from time import monotonic, sleep

from maa.agent.agent_server import AgentServer
from maa.context import Context
from maa.custom_action import CustomAction
from utils.logger import logger


@AgentServer.custom_action("CompleteClubLikes")
class CompleteClubLikes(CustomAction):
    """确认爱心变为已点赞后计数，达到设置的翻页上限后换帖继续。"""

    _MAX_PAGE_SWIPES = 6

    def run(self, context: Context, argv: CustomAction.RunArg) -> CustomAction.RunResult:
        try:
            param = json.loads(getattr(argv, "custom_action_param", "") or "{}")
            page_limit = int(param.get("max_page_swipes", self._MAX_PAGE_SWIPES))
        except (ValueError, TypeError, AttributeError):
            page_limit = self._MAX_PAGE_SWIPES
        page_limit = min(30, max(1, page_limit))
        controller = context.tasker.controller
        deadline = monotonic() + 120
        completed = 0
        switches = 0
        swipes = 0

        def active():
            return not context.tasker.stopping and monotonic() < deadline

        def wait(seconds):
            end = min(deadline, monotonic() + seconds)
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

        def report(text):
            logger.info(text)
            if active():
                context.run_action(
                    "club_like_progress",
                    pipeline_override={
                        "club_like_progress": {
                            "focus": {"Node.Action.Starting": f'<font color="DeepSkyBlue">{text}</font>'}
                        }
                    },
                )

        while active() and completed < 4:
            image = capture()
            if image is None:
                break
            target = hit("club_comment_unliked", image)
            if target is not None and target.best_result.box is not None:
                x, y, width, height = target.best_result.box
                if width <= 0 or height <= 0 or not active():
                    break
                if not controller.post_click(x + width // 2, y + height // 2).wait().succeeded:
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
                swipes = page_limit

            if swipes < page_limit:
                if not active():
                    break
                job = controller.post_swipe(970, 610, 970, 270, 450).wait()
                if not job.succeeded or not wait(0.6):
                    break
                swipes += 1
                report(f"情报社查找未点赞评论：翻页 {swipes}/{page_limit}，已完成 {completed}/4")
                continue

            if switches >= 4 or not active():
                break
            switches += 1
            report(f"情报社更换帖子 {switches}/4，保留点赞进度 {completed}/4")
            if not active():
                break
            detail = context.run_task("club_switch_like_topic")
            if detail is None or not detail.status.succeeded or not active():
                break
            swipes = 0

        success = completed == 4 and active()
        if not success and not context.tasker.stopping:
            logger.warning(f"情报社点赞未确认全部完成：{completed}/4，已停止继续翻找")
        return CustomAction.RunResult(success=success)
