#!/usr/bin/env python3
"""把仓库里的 assets + agent 合成 MaaFwApp 能 sync 的一份 PI 根。

interface.json 在 assets/，agent 在仓库根。Gradle 的 include 只能相对 assets 目录，
所以先摊到 Android/pi-root/：根上是 interface.json，旁边是 agent/。
"""

from __future__ import annotations

import json
import shutil
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
DEST = REPO / "Android" / "pi-root"
IGNORE = shutil.ignore_patterns("__pycache__", "*.pyc", ".git")


def copy_tree(src: Path, dest: Path) -> None:
    if dest.exists():
        shutil.rmtree(dest)
    shutil.copytree(src, dest, ignore=IGNORE)


def localize_android_copy(root: Path) -> None:
    """仅处理 Android 打包副本的显示文字。配置文件仍按原始选项名读写。"""
    account_key = "允许MAN管理qq和火影信息"
    account_label = "允许栗刻管理 QQ 和火影信息"
    for filename in ("startUp.json", "stronghold.json", "blackMarketMerchant.json", "tip.json"):
        path = root / "tasks" / filename
        data = json.loads(path.read_bytes())
        options = data["option"]
        if account_key in options:
            options[account_key]["label"] = account_label
        for entry in (*data["task"], *options.values()):
            if "description" in entry:
                entry["description"] = (
                    entry["description"]
                    .replace(account_key, account_label)
                    .replace("MAN会关闭气泡", "栗刻会关闭气泡")
                    .replace("请让 MAN 拖动地图", "请让栗刻拖动地图")
                    .replace("MAN不会对任何损失负责", "栗刻不会对任何损失负责")
                    .replace("开启后man默认", "开启后栗刻默认")
                    .replace("新的man包", "新版栗刻")
                )
        path.write_text(json.dumps(data, ensure_ascii=False, indent=4) + "\n", encoding="utf-8", newline="\n")

    # 两处流程和 Agent 共用同一句提示。按完整文案替换，保留节点名、标签和换行。
    old = "安卓端man-MaaFwApp目前不尝试唤起qq".encode()
    new = "栗刻目前不会自动打开 QQ".encode()
    for filename in (
        "resource/base/pipeline/Ninja_book.json",
        "resource/base/pipeline/Share.json",
        "agent/custom/reco/base.py",
    ):
        path = root / filename
        path.write_bytes(path.read_bytes().replace(old, new))


def main() -> int:
    assets = REPO / "assets"
    android_assets = assets / "android"

    if not (android_assets / "interface.json").is_file():
        print(f"missing {android_assets / 'interface.json'}", file=sys.stderr)
        return 1

    sys.path.insert(0, str(REPO / "tools" / "ci"))
    from configure import configure_ocr_model  # pyright: ignore[reportMissingImports]

    configure_ocr_model()

    if DEST.exists():
        shutil.rmtree(DEST)
    DEST.mkdir(parents=True)

    for child in assets.iterdir():
        if child.name == "android":
            continue
        target = DEST / child.name
        if child.is_dir():
            copy_tree(child, target)
        else:
            shutil.copy2(child, target)

    shutil.copy2(android_assets / "interface.json", DEST / "interface.json")

    copy_tree(REPO / "agent", DEST / "agent")
    localize_android_copy(DEST)

    for name in ("LICENSE", "CONTACT", "DISCLAIMER.md"):
        src = REPO / name
        if src.is_file():
            shutil.copy2(src, DEST / name)

    # Android 的启动图标为矢量图。关于页和项目内 Markdown 共用这份轻量位图。
    logo_png = REPO / "Android" / "brand" / "night-chestnut.png"
    (DEST / "docs" / "imgs").mkdir(parents=True, exist_ok=True)
    shutil.copy2(logo_png, DEST / "docs" / "imgs" / "logo.png")

    files = sum(1 for p in DEST.rglob("*") if p.is_file())
    print(f"{files} files -> {DEST}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
