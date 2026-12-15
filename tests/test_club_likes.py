import importlib.util
import json
import re
import sys
from pathlib import Path
from types import ModuleType, SimpleNamespace

import pytest

ROOT = Path(__file__).resolve().parents[1]
PIPELINE = json.loads((ROOT / "assets/resource/base/pipeline/Naruto_club.json").read_text(encoding="utf-8"))
TASK_SETTINGS = json.loads((ROOT / "assets/tasks/narutoClub.json").read_text(encoding="utf-8"))


@pytest.fixture
def club_action(monkeypatch):
    """Load the action without a native device or the agent's other registrations."""

    class CustomAction:
        RunArg = object
        RunResult = SimpleNamespace

    modules = {
        "maa": {},
        "maa.agent": {},
        "maa.agent.agent_server": {
            "AgentServer": SimpleNamespace(custom_action=lambda name: lambda action: action),
        },
        "maa.context": {"Context": object},
        "maa.custom_action": {"CustomAction": CustomAction},
        "utils.logger": {"logger": SimpleNamespace(info=lambda text: None, warning=lambda text: None)},
    }
    for name, attributes in modules.items():
        module = ModuleType(name)
        module.__dict__.update(attributes)
        monkeypatch.setitem(sys.modules, name, module)
    spec = importlib.util.spec_from_file_location("club_likes_under_test", ROOT / "agent/custom/action/club_likes.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class ClubSession:
    def __init__(self, module, monkeypatch, *, available_topic=4, reset_succeeds=True):
        self.now = 0.0
        self.topic = 0
        self.available_topic = available_topic
        self.reset_succeeds = reset_succeeds
        self.hit_count = 0
        self.cleared_counts = []
        self.swipes = 0
        self.available_after_swipes = 0
        self.clicks = 0
        self.messages = []
        self.warnings = []
        self.fail_capture = False
        self.fail_click = False
        self.fail_swipe = False
        self.fail_switch = False
        self.stop_on_switch = False
        self.stop_on_report = False
        self.stop_after_swipes = None
        self.stop_after_switches = None
        self.no_click_effect = False
        self.liked = set()
        self.tasker = SimpleNamespace(stopping=False, controller=self)
        self.cached_image = object()
        monkeypatch.setattr(module, "monotonic", lambda: self.now)
        monkeypatch.setattr(module, "sleep", self.sleep)
        monkeypatch.setattr(module, "logger", SimpleNamespace(info=self.messages.append, warning=self.warnings.append))

    def sleep(self, seconds):
        self.now += seconds

    @staticmethod
    def job(success=True):
        return SimpleNamespace(wait=lambda: SimpleNamespace(succeeded=success))

    def post_screencap(self):
        return self.job(not self.fail_capture)

    def post_click(self, x, y):
        assert x == 1130 and y in (209, 259, 309, 359)
        self.clicks += 1
        if not self.no_click_effect:
            self.liked.add((y - 209) // 50)
        return self.job(not self.fail_click)

    def post_swipe(self, *args):
        assert args == (970, 610, 970, 270, 450)
        self.swipes += 1
        if self.stop_after_swipes is not None and self.swipes >= self.stop_after_swipes:
            self.tasker.stopping = True
        return self.job(not self.fail_swipe)

    def run_recognition(self, name, image, override):
        if name == "club_comment_unliked":
            remaining = [index for index in range(4) if index not in self.liked]
            index = remaining[0] if remaining else 0
            return SimpleNamespace(
                hit=(
                    self.topic >= self.available_topic
                    and self.swipes >= self.available_after_swipes
                    and bool(remaining)
                ),
                best_result=SimpleNamespace(box=(1118, 200 + index * 50, 24, 18)),
            )
        assert name == "club_comment_liked"
        index = (override[name]["roi"][1] + 3 - 200) // 50
        return SimpleNamespace(hit=index in self.liked)

    def clear_hit_count(self, name):
        assert name == "club_like_feed_advance"
        self.cleared_counts.append(self.hit_count)
        if self.reset_succeeds:
            self.hit_count = 0
        return self.reset_succeeds

    def run_task(self, entry):
        assert entry == "club_switch_like_topic"
        if self.fail_switch:
            return SimpleNamespace(status=SimpleNamespace(succeeded=False))
        # MaaFramework counts successful hits across nested tasks in the same context.
        if self.hit_count >= PIPELINE["club_like_feed_advance"]["max_hit"]:
            return SimpleNamespace(status=SimpleNamespace(succeeded=False))
        self.hit_count += 1
        self.topic += 1
        self.liked.clear()
        if self.stop_on_switch or self.stop_after_switches is not None and self.topic >= self.stop_after_switches:
            self.tasker.stopping = True
        return SimpleNamespace(status=SimpleNamespace(succeeded=True))

    def run_action(self, entry, pipeline_override):
        assert entry == "club_like_progress"
        if self.stop_on_report and "更换帖子 1/" in str(pipeline_override):
            self.tasker.stopping = True

    def run(self, module, page_limit=1, topic_limit=6):
        args = SimpleNamespace(
            custom_action_param=json.dumps({"max_page_swipes": page_limit, "max_topic_switches": topic_limit})
        )
        return module.CompleteClubLikes().run(self, args).success


@pytest.mark.parametrize("available_topic", [0, 4, 5, 6])
def test_finds_likes_after_repeated_topic_switches(club_action, monkeypatch, available_topic):
    session = ClubSession(club_action, monkeypatch, available_topic=available_topic)
    assert session.run(club_action)
    assert session.topic == available_topic
    assert session.clicks == 4
    assert len(session.cleared_counts) == available_topic
    assert not session.warnings


@pytest.mark.parametrize("page_limit", [1, 6])
def test_search_ends_at_topic_limit_with_explicit_reason(club_action, monkeypatch, page_limit):
    session = ClubSession(club_action, monkeypatch, available_topic=99)
    assert not session.run(club_action, page_limit)
    assert session.topic == 6
    assert session.swipes == page_limit * 7
    assert session.clicks == 0
    assert "更换帖子上限 6 次" in session.warnings[-1]


def test_stale_feed_hits_are_reset_before_switching(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=1)
    session.hit_count = PIPELINE["club_like_feed_advance"]["max_hit"]
    assert session.run(club_action)
    assert session.cleared_counts == [3]


def test_failed_counter_reset_stops_before_opening_another_post(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, reset_succeeds=False)
    assert not session.run(club_action)
    assert session.topic == session.clicks == 0
    assert "无法重置" in session.warnings[-1]


@pytest.mark.parametrize("stop_attribute", ["stop_on_report", "stop_on_switch"])
def test_manual_stop_prevents_further_clicks(club_action, monkeypatch, stop_attribute):
    session = ClubSession(club_action, monkeypatch)
    setattr(session, stop_attribute, True)
    assert not session.run(club_action)
    assert session.topic <= 1
    assert session.clicks == 0
    assert not session.warnings


def test_screencap_failure_does_not_click_or_swipe(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=0)
    session.fail_capture = True
    assert not session.run(club_action)
    assert session.clicks == session.swipes == 0
    assert "未能读取评论画面" in session.warnings[-1]


def test_failed_click_does_not_count_a_like(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=0)
    session.fail_click = True
    assert not session.run(club_action)
    assert session.clicks == 1
    assert not any("点赞已确认" in message for message in session.messages)
    assert "点赞点击未执行成功" in session.warnings[-1]


def test_unchanged_heart_does_not_count_a_like(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=0)
    session.no_click_effect = True
    assert not session.run(club_action)
    assert session.clicks == 7
    assert not any("点赞已确认" in message for message in session.messages)


def test_search_can_finish_after_the_old_120_second_deadline(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=6)
    monkeypatch.setattr(club_action, "sleep", lambda seconds: session.sleep(31))
    assert session.run(club_action)
    assert session.topic == 6
    assert session.now > 120
    assert not session.warnings


@pytest.mark.parametrize("topic_limit", [1, 4, 9, 20])
def test_configured_topic_limit_is_used(club_action, monkeypatch, topic_limit):
    session = ClubSession(club_action, monkeypatch, available_topic=99)
    assert not session.run(club_action, topic_limit=topic_limit)
    assert session.topic == topic_limit
    assert session.swipes == topic_limit + 1
    assert f"更换帖子上限 {topic_limit} 次" in session.warnings[-1]


@pytest.mark.parametrize("unlimited", ["无限", "0", 0])
def test_unlimited_topic_switches_find_likes_beyond_the_old_limit(club_action, monkeypatch, unlimited):
    session = ClubSession(club_action, monkeypatch, available_topic=15)
    assert session.run(club_action, topic_limit=unlimited)
    assert session.topic == 15
    assert session.clicks == 4
    assert len(session.cleared_counts) == 15
    assert any("更换帖子 15/无限" in message for message in session.messages)
    assert not session.warnings


@pytest.mark.parametrize("page_limit", [45, 100, "无限", "0", 0])
def test_large_and_unlimited_page_limits_can_search_past_30_pages(club_action, monkeypatch, page_limit):
    session = ClubSession(club_action, monkeypatch, available_topic=0)
    session.available_after_swipes = 45
    assert session.run(club_action, page_limit=page_limit)
    assert session.swipes == 45
    assert session.topic == 0
    assert session.clicks == 4
    assert not session.warnings


@pytest.mark.parametrize("topic_limit", [6, "无限"])
def test_unlimited_pages_allow_manual_stop_after_120_seconds(club_action, monkeypatch, topic_limit):
    session = ClubSession(club_action, monkeypatch, available_topic=99)
    session.stop_after_swipes = 210
    assert not session.run(club_action, page_limit="无限", topic_limit=topic_limit)
    assert session.swipes == 210
    assert session.topic == session.clicks == 0
    assert session.now > 120
    assert not session.warnings


def test_unlimited_topic_switches_allow_manual_stop(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=99)
    session.stop_after_switches = 15
    assert not session.run(club_action, topic_limit="无限")
    assert session.topic == 15
    assert session.clicks == 0
    assert not session.warnings


def test_unconfirmed_heart_can_switch_topics_even_with_unlimited_pages(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=0)
    session.no_click_effect = True
    assert not session.run(club_action, page_limit="无限", topic_limit=2)
    assert session.clicks == 3
    assert session.swipes == 0
    assert session.topic == 2
    assert not any("点赞已确认" in message for message in session.messages)
    assert "更换帖子上限 2 次" in session.warnings[-1]


def test_failed_swipe_exits_unlimited_search(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=99)
    session.fail_swipe = True
    assert not session.run(club_action, page_limit="无限", topic_limit="无限")
    assert session.swipes == 1
    assert session.topic == session.clicks == 0
    assert "评论翻页未执行成功" in session.warnings[-1]


def test_failed_topic_switch_exits_unlimited_search(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=99)
    session.fail_switch = True
    assert not session.run(club_action, topic_limit="无限")
    assert session.swipes == 1
    assert session.topic == session.clicks == 0
    assert "未能打开其他帖子" in session.warnings[-1]


@pytest.mark.parametrize("bad_value", [-1, "", None, True, 1.5, "abc", [], {}])
@pytest.mark.parametrize("invalid_key", ["max_page_swipes", "max_topic_switches"])
def test_invalid_limits_fall_back_independently(club_action, monkeypatch, bad_value, invalid_key):
    session = ClubSession(club_action, monkeypatch, available_topic=99)
    params = {"max_page_swipes": 2, "max_topic_switches": 3, invalid_key: bad_value}
    result = club_action.CompleteClubLikes().run(
        session, SimpleNamespace(custom_action_param=json.dumps(params))
    )
    assert not result.success
    expected_topics = 6 if invalid_key == "max_topic_switches" else 3
    expected_pages = 6 if invalid_key == "max_page_swipes" else 2
    assert session.topic == expected_topics
    assert session.swipes == expected_pages * (expected_topics + 1)


@pytest.mark.parametrize("raw", ["", "{", "null", "[]", "7", '"text"', "{}"])
def test_missing_or_invalid_parameters_keep_both_defaults(club_action, monkeypatch, raw):
    session = ClubSession(club_action, monkeypatch, available_topic=99)
    result = club_action.CompleteClubLikes().run(session, SimpleNamespace(custom_action_param=raw))
    assert not result.success
    assert session.topic == 6
    assert session.swipes == 42


def test_legacy_numeric_page_setting_keeps_value_and_default_topic_limit(club_action, monkeypatch):
    session = ClubSession(club_action, monkeypatch, available_topic=99)
    result = club_action.CompleteClubLikes().run(
        session, SimpleNamespace(custom_action_param='{"max_page_swipes": 12}')
    )
    assert not result.success
    assert session.topic == 6
    assert session.swipes == 84


@pytest.mark.parametrize(
    "field_name, parameter",
    [
        ("翻页次数", "max_page_swipes"),
        ("换帖次数", "max_topic_switches"),
    ],
)
def test_task_settings_expose_both_numeric_and_unlimited_limits(field_name, parameter):
    # Keep the original option and input names so saved page limits survive the update.
    assert "点赞翻页上限" in TASK_SETTINGS["task"][0]["option"]
    option = TASK_SETTINGS["option"]["点赞翻页上限"]
    assert option["label"] == "点赞查找上限"
    field = next(field for field in option["inputs"] if field["name"] == field_name)
    assert field["default"] == "6"
    assert field["pipeline_type"] == "string"
    for value in ["0", "1", "30", "300", "无限"]:
        assert re.fullmatch(field["verify"], value)
    for value in ["", "-1", "1.5", "不限", "abc"]:
        assert not re.fullmatch(field["verify"], value)
    assert option["pipeline_override"]["club_like_mission"]["custom_action_param"][parameter] == f"{{{field_name}}}"
