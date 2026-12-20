<!-- markdownlint-disable MD033 MD041 -->
<p align="center">
  <img alt="栗刻 · 夜栗" src="Android/brand/night-chestnut.png" width="112" height="112">
</p>

<h1 align="center">栗刻</h1>

<p align="center">A daily task assistant for Naruto Mobile</p>

<p align="center">
  <a href="https://github.com/limo1020/narutomobile/releases/latest"><strong>Download for Android</strong></a> · <a href="Android/README.md">Build instructions</a> · <a href="LICENSE">AGPL-3.0</a>
</p>

<p align="center">
  <a href="README.md">简体中文</a> · <a href="README_EN.md">English</a>
</p>

栗刻 builds on [MaaAutoNaruto](https://github.com/duorua/narutomobile) and [MaaFwApp](https://github.com/Aliothmoon/MaaFwApp). The Android app supports on-device pairing, retries for missed tasks, adaptive power saving and time estimates.

## Get started on Android

1. Download the ARM64 APK from [this repository’s latest release](https://github.com/limo1020/narutomobile/releases/latest). You can install it over MAN 1.4.27 from this repository.
2. Open 栗刻 and follow the on-device pairing prompts, or use your existing Shizuku setup.
3. Select tasks and review their settings before starting. The community likes task defaults to six page swipes and six post switches. Enter `0` or `无限` to remove either limit.

For a same-server fortress event, add 要塞 under weekly tasks, choose the map quadrant and fortress name, then select 智能行进. The previous movement modes remain available for custom joystick layouts.

## Desktop and emulators

For the [upstream desktop app](https://github.com/duorua/narutomobile/releases/latest), use a 16:9 tablet resolution and lock the emulator in landscape. Check ADB bridging and disable background keep-alive before starting. The [upstream CLI](https://github.com/duorua/MaaAutoNaruto_cli) is distributed separately.

## FAQ

See the [FAQ documentation](docs/guide/faq.md)

## Usage Notes

See the [usage notes documentation](docs/guide/manual.md)

## Features

### Daily

- [x] Launch game

~~-[ ] Auto login~~ (You must log in manually if your session is lost)

- [x] Daily check-in
- [x] Daily Fortune (招财)
- [x] Like leaderboard
- [x] Send stamina
- [x] Daily share
- [x] Organization prayer
- [x] Points Tournament
- [x] Training Path
- [x] Survival Challenge
- [x] Squad Raid
- [x] Free recruitment
- [x] Monthly check-in and ramen
- [x] Guild Mission Hall
- [x] Stamina grinding (Elite Dungeon)
- [x] Stamina grinding (Gear Crafting, beta)
- [x] Stamina grinding (Shura Dungeon)
- [x] Land of Plenty
- [x] Claim activity chests
- [x] Claim mailbox rewards
- [x] Intel Bureau
- [x] Ninja Registration
- [x] Tencent VIP reward claim

### Combat

- [x] Adventure Mode story progression
- [x] Elite Dungeon progression
- [x] Shura Dungeon progression
- [x] Training Path progression
- [x] Weekly wins grind
- [x] Secret Realm (Water, Fire, Body)
- [x] Organization Fortress (cross-server not yet supported)
- [x] Heaven & Earth Battlefield
- [x] More modes [Hundred Ninja]
- [x] More modes [Traceless Battlefield]
- [x] More modes [Orochimaru Trial]
- [x] Rogue Ninja Pursuit (leader not yet supported)

### Shop

- [x] Shop exchange (in testing)
- [x] Black Market Merchant (usually a net loss — beware)

### Utility

- [x] Switch accounts
- [x] Log cleanup
- [x] Close game
- [x] Show touch overlay (debug)
- ~~[x] Completion marker (with auto-mas)~~ AUTO-MAS now supports MFW natively

### Events

- [x] Easy Helper
- [x] Easy Season
- [x] Secret Realm Weekly Chest

#### (The following are mini-game tasks)

- [x] Server-wide ban/pick arena
- [x] Fantasy Trial blessing grind (beta)
- [x] Hot Hands
- [x] Quick Victory
- [x] Summer Rewards
- [x] Gift Bell Ringing
- [x] Jutsu Card Monopoly
- [x] Champion Gift
- [x] Yamanaka Flower Shop
- [x] Red Packet Grab
- [x] Ninja Path Clash
- [x] Bond Pursuit
- [x] Konoha Snack Shop
- [x] New Year Post Office
- [x] Quiz Game
- [x] Gift Crafting / Delicious Cake
- [x] Treasure Trial (reward claim only for now)

### Kage Support

- [x] Land of Plenty
- [x] Guild Mission Hall (in testing)
- [x] Survival Challenge (in testing)
- [x] Squad Raid
- [x] Organization Prayer
- [x] Privilege Shop copper claim

### Secondary Password

- [x] Rogue Ninja Pursuit leader mode (in testing)
- [x] Stamina purchase (in testing)
- [x] Copper Fortune (in testing)
- [x] Squad Raid double rewards (in testing)

## Contributing

Please read the [development documentation](docs/develop/index.md)

## Acknowledgements

This project is powered by **[MaaFramework](https://github.com/MaaXYZ/MaaFramework)**!

The frontend of this project uses **[MFAAvalonia](https://github.com/MaaXYZ/MFAAvalonia)** and **[MaaFwApp](https://github.com/Aliothmoon/MaaFwApp)**.

During development, this project referenced and adapted code and documentation from **[M9A](https://github.com/MAA1999/M9A)**.

The upstream project also offers [MirrorChyan](https://mirrorchyan.com/zh/projects?rid=MaaAutoNaruto) downloads. Get the 栗刻 Android app from [GitHub Releases](https://github.com/limo1020/narutomobile/releases/latest).

Thanks to all the contributors of this project:

[![Contributors](https://contrib.rocks/image?repo=duorua/narutomobile)](https://github.com/duorua/narutomobile/graphs/contributors)

### Join us

General chat: 1047724031

Beta testing: 801637524 (we need more screenshot contributors and beta testers!)

Development: 984076079

## Important Notice

The development team commits that this project will not modify the game itself or any related configuration files. This project is open-sourced under the AGPL-3.0 license. Key terms are summarized below:

- **Author:** The MaaAutoNaruto project is authored by MaaAutoNaruto-DevGroup. All rights of MaaAutoNaruto-DevGroup are licensed to [duorua (@duorua)](https://github.com/duorua). Only this authorized person may represent MaaAutoNaruto-DevGroup in exercising all rights.
- **Usage:** Users of MaaAutoNaruto may use this software freely at their own discretion. Under the AGPL-3.0 license, MaaAutoNaruto-DevGroup bears no liability for any losses that may result from its use.
- **Distribution:** MaaAutoNaruto may be freely distributed by anyone, including for commercial profit. When distributing the software directly, the distributor must comply with the AGPL-3.0 license by providing recipients with the project URL, the complete software source code, and the original AGPL-3.0 license text. When distributing a modified version, the distributor must provide the project URL, a complete copy of the pre-modification source code, and the original AGPL-3.0 license text. Violators may face legal consequences. Those engaging in commercial activities with this project must establish their own customer communities and provide their own after-sales support; they may not direct customers to official communities maintained or operated by the MaaAutoNaruto project team. Anyone profiting from open-source community resources will be blacklisted and publicly named.
- **Dissemination:** MaaAutoNaruto in principle allows free dissemination of this software, provided that in all cases the original copyright notice is retained and the existence of MaaAutoNaruto-DevGroup is not concealed. Due to the nature of this software, MaaAutoNaruto-DevGroup respectfully asks that no one mention MaaAutoNaruto or related automation software in official game media (including official accounts and communities) or in game-related content (including fan groups, offline events, and game content discussions). Thank you for your understanding.
- **Derivatives:** MaaAutoNaruto may be further developed or utilized by anyone. Under the AGPL-3.0 license, any derivative works must also be open-sourced under AGPL-3.0 or a compatible license when redistributed.
- **Logos and Artwork:** The `MaaAutoNaruto logo` is not covered by the open-source license. Copyright belongs to [duorua (@duorua)](https://github.com/duorua), and commercial use rights belong to [duorua (@duorua)](https://github.com/duorua). Software users are granted only non-commercial usage rights. You may not use the `MaaAutoNaruto logo` without authorization on the grounds that the open-source license has been granted, nor may you use it for any commercial purpose without permission. The `Do Not Discuss` image used in announcements is subject to the same restrictions. Special thanks to [导演小Z (@daoyanxiaoz)](https://github.com/daoyanxiaoz) for creating the `Do Not Discuss` artwork.

The above terms supplement and emphasize the AGPL-3.0 license as it applies to this project. For anything not mentioned here, the AGPL-3.0 license prevails. In case of conflict, these terms prevail. If anything is unclear, please open an Issue to ask. In the event of a dispute over content not addressed in Issues, MaaAutoNaruto-DevGroup holds final interpretive authority.
