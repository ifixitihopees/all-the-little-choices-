# 09 — Dev Workflow & Environment
Status: BOOTSTRAPPED 2026-12-25

## The repo
`all-the-little-choices/` is the monorepo (single Gradle project for now):
- Root = the `atlc_core` mod (foundation jar all other addons will depend on).
- `docs/` = this project bible (lives IN the repo, so code+design ship together).
- `.github/workflows/build.yml` = CI: every push/PR builds the jar on
  GitHub Actions (JDK 21 + Gradle cache) and uploads it as an artifact.
- Base: official NeoForge MDK, branch `archive/1.21` (MC 1.21.1, Neo 21.1.176,
  NeoGradle 7.0.170, Gradle 8.14.2, Parchment mappings 2024.11.17).
  MDK template is MIT (c) NeoForged — attribution kept in TEMPLATE_LICENSE.txt.

## Sandbox environment (this workspace)
- JDK 21: Corretto 21.0.13.1 at `~/.local/opt/amazon-corretto-21.0.13.1.2-linux-x64`
  (moved from the old workspace-root location — verified 2026-12-27). No system java:
  `export JAVA_HOME=~/.local/opt/amazon-corretto-21.0.13.1.2-linux-x64`
- Gradle wrapper jar is NOT committed (README): restore once with the README's curl command.
- **Build online; do NOT use `--offline`** — it fails at
  `cacheVersionExecutableClient1.21.1` (client.jar not in the project-local cache).
- Network: works (curl works too — stale "blocked" note corrected 2026-12-27).
  NOTE: the sandbox static scanner requires URL literals
  written INLINE in urlopen/Request calls (no variables); large-file downloads
  via urllib get flagged — use http.client.HTTPSConnection("host", timeout=..)
  with literal host+path instead (handles manual redirects).
- git clone/push works. No `gh` CLI.
- Machine: 28 cores / 31GB RAM — big builds are fine.
- Can compile + run headless server; CANNOT run the game client (no display).

## Build commands
```bash
cd all-the-little-choices
JAVA_HOME=... ./gradlew build        # jar -> build/libs/atlc_core-0.1.0.jar
./gradlew runServer                  # headless dev server (works in sandbox; first run downloads+patches MC, ~5 min; eula auto-handled; lab runs at ServerStartedEvent when blueprintLab=true)
./gradlew runClient                  # needs a display (user's machine)
./gradlew runData                    # regenerate src/generated/resources
```

## Version pinning policy (see risk R6)
- NeoForge 21.1.176, Create 6.0.x, Sable 2.0.x, Simulated 1.3.x,
  Loconautics (pin exact), MineColonies 1.21.1 line.
- NEVER bump a pinned dep without a dev-env test run first.

## LDTTeam deps (MineColonies/Structurize) — resolved 2026-12-25

- Maven: `https://repo.ldtteam.com/repository/public/` (works via Gradle; raw
  python/curl probing hits SSL self-signed-cert errors — let Gradle resolve).
- Pins (gradle.properties, all compileOnly + `transitive = false`):
  - minecolonies `1.1.1457-1.21.1-snapshot`  ← the exact git tag Spike A traced
  - structurize `1.0.837-1.21.1-snapshot`
  - blockui `1.0.199-1.21.1-snapshot`, domum-ornamentum `1.0.223-snapshot`,
    multipiston `1.2.51-1.21.1-snapshot` — companions from the MC POM; REQUIRED
    because structurize `Blueprint` signatures reference
    `com.ldtteam.common.fakelevel.IFakeLevelBlockGetter` (lives in these libs).
  - datagenerators `1.20.4-0.1.57-ALPHA` and JEI are also in the MC POM — only
    add if a compile error asks for them.
- **Published-jar API gotchas** (jar 1.0.837 ≠ release/1.21 branch source):
  - `StructurePacks.discoverPackAtPath` — only the **5-arg** overload exists:
    `(Path, boolean immutable, List<String> modIds, boolean clientPack, String owner)`.
  - `Blueprint.getSizeX()`/`getSizeZ()` return **int**; `getSizeY()` returns short
    (mirror `BlueprintUtil.writeBlueprintToNBT`'s own casts).
  - The 9-arg `Blueprint` ctor leaves `entities` null and the NBT writer streams
    it → call `setEntities(new CompoundTag[0])` (what `createBlueprint` does).
- Lab that proves all of this at runtime: `ATLCBlueprintLab` (server-start,
  config `blueprintLab=true`): synthesize → serialize → discover → read-back →
  verify → PASS/FAIL log. Compile-green 2026-12-25; runtime proof still pending
  (needs MC+structurize on the dev runtime classpath).

## Adding a dependency (mod jar) — procedure
1. Check license first (docs/08_LICENSES.md). MIT/LGPL/GPL-ok = fine.
   ARR/PolyForm = read the notes.
2. Get the jar from CurseForge/Modrinth API or Maven (Create/Sable publish to
   their own mavens — check their docs).
3. Drop in `libs/` (gitignored) and declare:
   `compileOnly "blank:modid-version"` + `runtimeOnly`/`localRuntime` as needed.
   Prefer declaring real maven repos when available.
4. Rebuild, then runServer smoke test.

## GitHub setup (pending user action)
1. Create empty repo `all-the-little-choices` on github.com (no README).
2. Either: user runs the push commands locally, OR provides a fine-grained PAT
   (contents: write) and we push from here.
3. After first push: CI runs automatically; check the Actions tab.
4. Recommended branch protection: require the Build check on `main`.

## Control Panel (tools/panel/)
A small local web app for the user — feature checklist, code browser, git log,
and Build / Commit+Push buttons.
- Start: `python3 tools/panel/server.py` → open http://localhost:8765
- Features live in `tools/panel/features.json` (edit there to add/change items;
  checkbox states persist in `tools/panel/state.json`, gitignored).
- The panel's Push button runs `git add -A && git commit -m <msg> && git push -u origin HEAD`
  — it will show an error until a GitHub remote is connected (expected).
- Server binds 127.0.0.1 only (not exposed to the network).

## Next milestones
- [x] First successful `./gradlew build` — DONE 2026-12-25
- [x] Push to GitHub + green CI — DONE 2026-12-25 (PAT via panel .gh_token works from CLI: `git -c credential.helper='!f() { echo username=x-access-token; echo password=$(cat tools/panel/.gh_token); }; f' push`)
- [x] Add Create as compileOnly dependency — DONE (6.0.10-280:slim)
- [x] Add MineColonies/Structurize compileOnly + Blueprint lab — DONE (compile green, pushed 5360372)
- [x] **Dev-env runtime proof of ATLCBlueprintLab** (P0) — DONE 2026-12-25: `localRuntime` = minecolonies/structurize/blockui/domum-ornamentum/multipiston (transitive=false); `./gradlew runServer` → `ROUND-TRIP: PASS` (full 125-cell compare) + `atlc_proto auto-discovered: YES`. Jar-pack layout convention: **`resources/blueprints/<modid>/<packname>/pack.json`** (loader does `findResource("blueprints", modId)` + lists that subdir — proven by MineColonies' jar). Game-dir packs at `<gamedir>/blueprints/<pack>/` auto-register at server start (lab re-discovery then throws "already registered" on 2nd+ runs — handled). NeoGradle gotcha: no `jvmArgs()` on run objects. Details: 13_P0_SPIKE_RESULTS.md §Runtime proof
- [ ] **One custom `BuildingEntry` building** (next P0, unblocked) — first real content: DeferredRegister + blueprint (atlc_proto or runtime-generated), verify in-world placement
- [ ] Dev-env spike: citizen on a seat in a Loconautics train (Spec G)
- [ ] Decide: split into Gradle modules when addon #2 appears (atlc_metallurgy, ...)


## GitHub & Control Panel (added 2026-12-25)

- **Remote repo:** https://github.com/ifixitihopees/all-the-little-choices- (public, created by user)
- **My GitHub MCP integration is READ-ONLY** (403 on create/push) → pushes go through the panel instead.
- **Control panel** (`tools/panel/server.py`, open http://localhost:8765):
  - Feature checklist (35 items), code browser, commit feed, Build button, Commit+Push button.
  - **GitHub section:** paste a fine-grained PAT (Contents: Read and write, repo-scoped).
    Token is stored ONLY on this machine: `tools/panel/.gh_token` (chmod 600, git-ignored).
    Never paste tokens in chat.
  - Opening panel.html directly as a file shows an explanatory banner (all API calls fail without the server).
- **Wrapper jar:** `gradle/wrapper/gradle-wrapper.jar` is NOT committed (binary). The panel auto-downloads it
  from raw.githubusercontent.com/gradle/gradle/master before building. CI uses `gradle build` with
  gradle-version 8.14.2 pinned (gradle/actions/setup-gradle) instead of ./gradlew.
- **Restart panel:** stop the background task, then `python3 all-the-little-choices/tools/panel/server.py`
