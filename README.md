# Mining XP HUD (Minecraft 26.4.1, Fabric)

## Get the jar

Download it from the [latest release](https://github.com/GamblingAsian/mining-xp-hud/releases/latest)
and put it in your `mods` folder with Fabric Loader 0.20.1+ and Fabric API for 26.4.1.
Minecraft 26.4.1 needs Java 25.

## Change the mod

The code is in normal files here, not in a zip. The `build` workflow builds it and tests it in
the real game on every push.

- **One file:** open it on GitHub, press the pencil, edit and commit.
- **A new copy of the whole project, from a zip:** unzip it on your computer and open the
  `mining-xp-hud` folder inside. On the repository's main page press **Add file > Upload files**
  and drag in everything from that folder, not the folder itself and not the zip. Files with the
  same name are replaced. Files that the new copy no longer has must be deleted by hand.
  Start from the newest code, or the upload undoes later changes.

To send the change to players, also raise `version` in `gradle.properties`.

To build on your own computer: `./gradlew build` with JDK 25.

## Auto update

Every green build on the main branch publishes a release named after `version` in
`gradle.properties`. The mod checks it at launch, downloads a newer jar and swaps it in when
the game closes. The repository must be public.

## Use

| Action | How |
| --- | --- |
| Refresh from the server | `/xpinfo` |
| Check for and download a new version | `/updatexphud` |
| Reset session time and XP | `/xphud reset` |
| Settings and drag to move | `K` |
| Reorder, show or hide HUD lines | `K`, then **Lines** |
| Show or hide | `N` |
| Enter values by hand | `/xphud xp 123456`, `/xphud rank G`, `/xphud prestige 3` |
| Record server text for 30s | `/xphud debug` |
| Reload an edited config | `/xphud reload` |

Settings are saved in `config/miningxphud.json`.

All settings are also in the [MineBounds Mod Menu](https://github.com/GamblingAsian/minebounds-mod-menu) (F8), if you have that mod.

## How the server's progression works

From https://minebounds.com/wiki/ranks: ranks A to Z in each prestige, prestiges up to 40.
"XP Before It" is the total for one whole A to Z run. No per-rank XP table is published,
so the start of each rank is worked out from totals the server sent (`RankCurve`).
The bar and the XP line cover the current rank only.

## Not finished yet

- The mod sends `/xpinfo` by itself after you join, rank up or prestige (**Auto refresh** under `K`).
  Those replies stay out of chat unless **Quiet refresh** is off.
- When Total XP covers the whole run, the HUD turns gold and a sound plays (**Prestige alert**).
  It only looks at XP, not gems.
  In between, XP popups on the boss bar are added to it (they already include enchant XP).
- Prestige and rank are read from the pickaxe badge on the boss bar.
- **Layout** follows the written description, not the reference image.
- A chest-style menu reply is not read.
