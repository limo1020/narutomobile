import json
import re
from decimal import Decimal

from maa.agent.agent_server import AgentServer
from maa.context import Context
from maa.custom_recognition import CustomRecognition
from numpy import ndarray
from utils.logger import logger

from ..utils import get_digit_count


@AgentServer.custom_recognition("FindToChallenge")
class FindToChallenge(CustomRecognition):
    """
    在积分赛中寻找可以挑战的对象

    默认挑战战力最低的敌队;
    select_highest 为 True 时,改为在战力低于我方的敌队中挑战排名最高的一个;
    """

    select_highest = False

    def analyze(
        self,
        context: Context,
        argv: CustomRecognition.AnalyzeArg,
    ) -> CustomRecognition.AnalyzeResult:
        param = json.loads(argv.custom_recognition_param)
        fource_battle = param.get("fource_battle", False)
        skip_if_no_opponent = param.get("skip_if_no_opponent", False)
        if fource_battle:
            logger.info("当前配置:强制挑战")
        else:
            logger.info("当前配置:非强制挑战")

        if self.select_highest:
            logger.info("当前策略:优先挑战排名最高的敌队")
        else:
            logger.info("当前策略:优先挑战战力最低的敌队")

        logger.info("尝试读取我方小队战力...")
        team_senryoku = self.get_senryoku(context, argv.image, [271, 337, 178, 29])
        if team_senryoku is None and not fource_battle:
            return CustomRecognition.AnalyzeResult(
                box=None,
                detail={"reason": "team_power_unreadable"},
            )

        # 积分赛选择对手页面中一般上面两个是排名大于自己,下面两个是排名小于自己.排名高的在上面
        enemy_rois = [
            [841, 234, 115, 32],
            [841, 352, 113, 32],
            [841, 471, 115, 32],
            [841, 589, 111, 29],
        ]

        logger.info("尝试读取敌方小队战力...")

        enemy_senryoku = []

        for roi in enemy_rois:
            senryoku = self.get_senryoku(
                context,
                argv.image,
                roi,
            )
            if senryoku is None:
                logger.warning(f"无法解析战力文本: {enemy_rois.index(roi) + 1}")
            enemy_senryoku.append(senryoku)

        idx = self.pick_target(enemy_senryoku, team_senryoku or 0, fource_battle)
        if idx is None:
            all_readable = all(value is not None for value in enemy_senryoku)
            if skip_if_no_opponent and all_readable and not fource_battle:
                return CustomRecognition.AnalyzeResult(
                    box=[0, 0, 1, 1],
                    detail={"reason": "no_suitable_opponent"},
                )
            return CustomRecognition.AnalyzeResult(
                box=None,
                detail={"reason": "no_suitable_opponent" if all_readable else "enemy_power_unreadable"},
            )

        if skip_if_no_opponent:
            return CustomRecognition.AnalyzeResult(box=None, detail={})

        logger.info(f"挑战敌队{idx + 1}!")
        targets = [
            [986, 195, 92, 39],
            [987, 312, 92, 39],
            [988, 430, 92, 39],
            [987, 548, 92, 39],
        ]

        return CustomRecognition.AnalyzeResult(
            box=targets[idx],
            detail={},
        )

    def pick_target(
        self,
        enemy_senryoku: list[int | None],
        team_senryoku: int,
        fource_battle: bool,
    ) -> int | None:
        """
        按当前策略选出要挑战的敌队下标，返回 None 表示放弃本次挑战
        """
        if self.select_highest:
            for idx, senryoku in enumerate(enemy_senryoku):
                if senryoku is not None and senryoku < team_senryoku:
                    logger.info(f"敌队{idx + 1}排名最高且战力低于我方：{senryoku / 10000}万")
                    return idx

            if not fource_battle:
                logger.info("没有战力低于我方的敌队，溜了溜了。")
                return None

        readable = [value for value in enemy_senryoku if value is not None]
        if not readable:
            logger.warning("敌方战力尚未识别完成，等待页面稳定后重试")
            return None

        min_enemySenryoku = min(readable)
        idx = enemy_senryoku.index(min_enemySenryoku)
        logger.info(f"敌队{idx + 1}战力最低：{min_enemySenryoku / 10000}万")

        if (min_enemySenryoku > team_senryoku) and (not fource_battle):
            logger.info("没一个打得过的，溜了溜了。")
            return None

        return idx

    def get_senryoku(self, context: Context, image: ndarray, roi: list[int], default=None) -> int | None:
        """
        获取战力
        """
        _, source_text = get_digit_count(context, image, roi, default=default)
        if source_text is None:
            logger.error(f"无法解析战力 ROI: {roi}")
            return None

        text = re.sub(r"[\s,，]", "", source_text)
        match = re.search(r"([0-9]+(?:\.[0-9]+)?)(万|亿)?", text)
        if match is None:
            logger.warning(f"无法解析战力文本: {source_text}")
            return None

        multiplier = {"万": 10000, "亿": 100000000}.get(match[2], 1)
        value = int(Decimal(match[1]) * multiplier)
        if value <= 0:
            return None

        logger.info(f"读取到战力：{value}")
        return value


@AgentServer.custom_recognition("FindToChallengeHighest")
class FindToChallengeHighest(FindToChallenge):
    """
    在战力低于我方的敌队中,挑战排名最高的一个
    """

    select_highest = True
