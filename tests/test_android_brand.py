import importlib.util
import json
import re
import shutil
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
TASKS = ("startUp", "tip", "blackMarketMerchant", "stronghold")
FOCUS = ("resource/base/pipeline/Ninja_book.json", "resource/base/pipeline/Share.json", "agent/custom/reco/base.py")


@pytest.mark.parametrize(
    ("distribution", "app_id", "label"),
    [("public", "man", "栗刻"), ("internal", "man.ci", "栗刻 内测版")],
)
def test_android_build_identity(tmp_path, distribution, app_id, label):
    spec = importlib.util.spec_from_file_location("identity", ROOT / "tools/configure_android_app_identity.py")
    identity = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(identity)
    profile = tmp_path / "profile.yaml"
    shutil.copyfile(ROOT / "Android/profile.yaml", profile)
    identity.configure(profile, distribution, "arm64-v8a")
    contents = profile.read_text(encoding="utf-8")
    assert f"  id: {app_id}\n  label: {label}\n" in contents
    assert "  abi: [arm64-v8a]\n" in contents
    identity.configure(profile, distribution, "arm64-v8a")
    assert profile.read_text(encoding="utf-8") == contents


@pytest.fixture
def branded(tmp_path):
    spec = importlib.util.spec_from_file_location("prepare_android_pi", ROOT / "tools/prepare_android_pi.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    files = [*(f"tasks/{name}.json" for name in TASKS), *FOCUS]
    for name in files:
        source = ROOT / name if name.startswith("agent/") else ROOT / "assets" / name
        target = tmp_path / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, target)
    module.localize_android_copy(tmp_path)
    first = {name: (tmp_path / name).read_bytes() for name in files}
    module.localize_android_copy(tmp_path)
    assert first == {name: (tmp_path / name).read_bytes() for name in files}
    return tmp_path


def test_only_task_display_fields_change(branded):
    key = "允许MAN管理qq和火影信息"
    for name in TASKS:
        path = f"tasks/{name}.json"
        current = json.loads((branded / path).read_bytes())
        original = json.loads((ROOT / "assets" / path).read_bytes())
        if name == "startUp":
            account = current["option"][key]
            assert account.pop("label") == "允许栗刻管理 QQ 和火影信息"
            assert account["default_case"] == "No"
        for data in (current, original):
            for item in (*data["task"], *data["option"].values()):
                copy = item.pop("description", "")
                if data is current:
                    assert not re.search(r"(?<![a-z])man(?![a-z])", copy, flags=re.IGNORECASE)
        assert current == original


def test_only_fixed_qq_message_changes(branded):
    for path in FOCUS:
        source = ROOT / path if path.startswith("agent/") else ROOT / "assets" / path
        current = (branded / path).read_bytes()
        message = "栗刻目前不会自动打开 QQ".encode()
        assert message in current
        assert current.replace(message, "安卓端man-MaaFwApp目前不尝试唤起qq".encode()) == source.read_bytes()
