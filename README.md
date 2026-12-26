# All the Little Choices

A Minecraft **1.21.1 NeoForge** modpack + custom addon suite: zero-magic realism
civilization progression from Medieval to far future, built on Create,
Create: Aeronautics (Sable physics), Create: Loconautics (physics trains),
Waterworks, Creating Space, Multiblocked2, and MineColonies.

Goal: longer — but *more enjoyable* — than GregTech New Horizons, through tech
progression and a living workforce, not grind walls.

## Repository layout

```
├── docs/            Project bible (design doc, specs, licenses, task tracker)
│   └── 00_MASTER_INDEX.md   <- start here
├── src/             ATLC Core mod (foundation for all custom addons)
├── .github/         CI (builds on every push, uploads jar artifact)
└── gradle files     NeoForge MDK 1.21.1 (NeoGradle 7.0.170)
```

## Building

Requires JDK 21. Note: the gradle **wrapper jar is not committed** (it's a binary
and this repo is pushed as text). The Control Panel downloads it automatically
before building. For manual `./gradlew` use on a fresh clone, restore it once with:

curl -L -o gradle/wrapper/gradle-wrapper.jar https://raw.githubusercontent.com/gradle/gradle/master/gradle/wrapper/gradle-wrapper.jar

```bash
./gradlew build        # compile + test -> build/libs/atlc_core-0.1.0.jar
./gradlew runClient    # launch dev client (needs a display)
./gradlew runServer    # launch dev server (headless OK)
./gradlew runData      # regenerate data (recipes/loot/tags)
```

## Custom addon roadmap (specs in docs/06_ADDON_SPECS/)

| Spec | System | Status |
|---|---|---|
| A | Parametric metallurgy (data components) | drafted |
| B | Realistic material properties | drafted |
| C | Modular colony segments (9 eras x 7 levels) | drafted |
| D | Citizen stats & generational inheritance | drafted |
| E | Thread-safe background simulation | drafted |
| F | Building scaling & structural integrity | drafted |
| G | MineColonies x trains compat | researched (green light) |

## License

**Code: GPL-3.0-only** (DEC-015, 2026-12-26 — supersedes DEC-010's MIT; see
docs/04_DECISION_LOG.md). Rationale: align with MineColonies/Structurize (both GPL-3.0),
whose public APIs atlc_core compiles against — a clean, unambiguous license boundary.
Based on the NeoForge MDK template (c) NeoForged, MIT (unmodified template portions).

**Dependency licenses (verified 2026-12-26 via GitHub API):** MineColonies + Structurize =
GPL-3.0; Create = MIT; Multiblocked2/KubeJS = LGPL-3.0. This repo does NOT bundle or fork
any third-party mod jars — atlc_core uses `compileOnly` API deps and ships as a separate jar.
Full table: docs/08_LICENSES.md.
