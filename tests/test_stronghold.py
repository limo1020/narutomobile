import importlib.util
import json
import sys
from pathlib import Path
from types import ModuleType, SimpleNamespace

import numpy as np
import pytest

ROOT = Path(__file__).resolve().parents[1]
FIELD = "stronghold_in_stronghold"
MAP = "stronghold_in_map"
QUEUE = "stronghold_in_match"
BATTLE = "stronghold_fighting"


@pytest.fixture
def patrol(monkeypatch):
    class CustomAction:
        RunResult = SimpleNamespace
        RunArg = SimpleNamespace

    modules = {
        "maa": {},
        "maa.agent": {},
        "maa.agent.agent_server": {"AgentServer": SimpleNamespace(custom_action=lambda name: lambda cls: cls)},
        "maa.context": {"Context": object},
        "maa.custom_action": {"CustomAction": CustomAction},
        "utils.logger": {"logger": SimpleNamespace(warning=lambda text: None)},
    }
    for name, values in modules.items():
        module = ModuleType(name)
        module.__dict__.update(values)
        monkeypatch.setitem(sys.modules, name, module)
    spec = importlib.util.spec_from_file_location("patrol", ROOT / "agent/custom/action/stronghold.py")
    loaded = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(loaded)
    return loaded


def scene(h=720, w=1280):
    return np.random.default_rng(42).integers(25, 195, (h, w, 3), dtype=np.uint8)


class Round:
    def __init__(self, module, monkeypatch):
        self.now = 0
        self.hits = {QUEUE: 0, BATTLE: 0, MAP: 1}
        self.cleared = []
        self.steps = []
        self.messages = []
        self.fail = False
        self.image = scene()
        self.tasker = SimpleNamespace(controller=self, stopping=False)
        self.args = SimpleNamespace(
            task_detail=SimpleNamespace(task_id=1), reco_detail=SimpleNamespace(hit=True), node_name=FIELD
        )
        self.agent = module.StrongholdPatrol()
        monkeypatch.setattr(module, "monotonic", lambda: self.now)
        monkeypatch.setattr(module, "_notice", self.messages.append)

    def get_hit_count(self, name):
        return self.hits[name]

    def clear_hit_count(self, name):
        self.cleared.append(name)
        return True

    @property
    def cached_image(self):
        if self.image is None:
            raise RuntimeError("cache empty")
        return self.image

    def run_action(self, name, pipeline_override):
        assert name == "stronghold_patrol_step"
        step = pipeline_override[name]
        assert step["action"] == "Swipe"
        assert step["begin"] == [218, 551, 1, 1]
        assert step["pre_delay"] == step["post_delay"] == 0
        assert step["duration"] == 180
        assert step["end_hold"] in (460, 780)
        assert not self.tasker.stopping
        self.steps.append(tuple(step["end"][:2]))
        return SimpleNamespace(success=not self.fail)

    def advance(self, count=1, delta=1):
        for _ in range(count):
            self.now += delta
            assert self.agent.run(self, self.args).success


@pytest.mark.parametrize(("h", "w"), [(360, 640), (720, 1280), (1080, 1920)])
def test_background_sampling_ignores_buttons_character_and_brightness(patrol, h, w):
    image = scene(h, w)
    sample = patrol._sample(image)
    assert sample.shape == (48, 80) and sample.nbytes == 7680 and not np.shares_memory(sample, image)
    screen = image + 20
    screen[: h // 6] = 0
    screen[:, w * 4 // 5 :] = 255
    screen[h * 2 // 5 : h * 3 // 5, w * 45 // 100 : w * 55 // 100] = 255
    assert not patrol._moved(sample, patrol._sample(screen))
    assert patrol._moved(sample, patrol._sample(np.roll(image, -63, axis=1)))


def test_stall_tries_both_detours_then_backs_off_and_rechecks(patrol, monkeypatch):
    r = Round(patrol, monkeypatch)
    r.advance()
    assert not r.steps
    r.advance(7)
    assert r.steps == [(296, 551)] * 2 + [(279, 503)] * 2 + [(279, 599)] * 2
    r.advance()
    assert len(r.steps) == 6
    r.advance()
    assert r.steps[-1][0] < 218
    assert len(r.messages) == 1
    assert r.cleared == ["stronghold_find_stronghold"]


def test_remembers_open_detour_and_resumes_forward(patrol, monkeypatch):
    r = Round(patrol, monkeypatch)
    r.advance(6)
    assert r.steps[-1] == (279, 599)
    for _ in range(2):
        r.image = np.roll(r.image, 53, axis=1)
        r.advance()
    assert r.steps[-1] == (296, 551)
    r.advance(2)
    assert r.steps[-1] == (279, 599)


def test_no_match_releases_for_recheck_then_turns_and_increases_interval(patrol, monkeypatch):
    r = Round(patrol, monkeypatch)
    for _ in range(20):
        r.image = np.roll(r.image, 41, axis=1)
        r.advance()
    assert r.steps == [(296, 551)] * 17 + [(140, 551)]
    assert len(r.messages) == 1 and "未匹配" in r.messages[0]
    for _ in range(35):
        r.image = np.roll(r.image, 37, axis=1)
        r.advance()
    assert len(r.messages) == 2 and r.steps[-1][0] == 140
    r.advance()
    assert r.steps[-1] == (296, 551)


@pytest.mark.parametrize("event", [MAP, QUEUE, BATTLE, "new-task", "paused"])
def test_new_scene_never_inherits_a_stuck_joystick(patrol, monkeypatch, event):
    r = Round(patrol, monkeypatch)
    r.advance(4)
    assert r.steps[-1][1] < 551
    if event == "paused":
        r.now += 9
    elif event == "new-task":
        r.args.task_detail.task_id += 1
    else:
        r.hits[event] += 1
    r.advance()
    assert len(r.steps) == 3
    r.advance()
    assert r.steps[-1] == (296, 551)
    assert len(r.cleared) == 2


@pytest.mark.parametrize("bad", [None, np.zeros((720, 1280, 3), np.uint8), scene(360, 360), scene(40, 52)])
def test_unusable_cache_never_moves(patrol, monkeypatch, bad):
    r = Round(patrol, monkeypatch)
    r.image = bad
    r.advance(12)
    assert not r.steps and len(r.messages) == 1


def test_stopping_missing_ocr_and_failed_action(patrol, monkeypatch):
    r = Round(patrol, monkeypatch)
    r.advance()
    r.tasker.stopping = True
    assert not r.agent.run(r, r.args).success
    r.tasker.stopping = False
    r.args.reco_detail.hit = False
    assert not r.agent.run(r, r.args).success
    r.args.reco_detail.hit = True
    r.args.node_name = QUEUE
    assert not r.agent.run(r, r.args).success
    assert not r.steps
    r.args.node_name = FIELD
    r.fail = True
    assert not r.agent.run(r, r.args).success
    r.fail = False
    r.advance()
    assert len(r.steps) == 1


def test_smart_option_preserves_scene_checks_and_legacy_modes():
    task = json.loads((ROOT / "assets/tasks/stronghold.json").read_text("utf8"))
    opt = task["option"]["要塞定位与行进"]
    cases = {c["name"]: c.get("pipeline_override", {}) for c in opt["cases"]}
    assert opt["default_case"] == "智能行进"
    assert not cases["原版"]
    smart, stable = cases["智能行进"], cases["稳定位移"]
    for name in ["stronghold_find_stronghold", "stronghold_to_stronghold"]:
        assert smart[name] == stable[name]
    assert stable[FIELD]["end_hold"] == 1150
    assert smart[FIELD]["custom_action"] == "StrongholdPatrol"
    for name in [FIELD, QUEUE, "stronghold"]:
        order = smart[name]["next"]
        assert all(order.index(scene) < order.index(FIELD) for scene in (MAP, BATTLE, QUEUE))
    assert all("recognition" not in diff and "expected" not in diff for diff in smart.values())
