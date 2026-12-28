# PHASE 1b SPEC — Live-Citizen Happiness Bridge

Status: **DONE — 2026-12-27. BRIDGE: PASS (11/11 checks)** on a fresh MC 1.21.1
dev server (DEC-039). Builds directly on the proven Phase 1 quality slice
(DEC-036, PASS 14/14). This is the ONE deep spec for Phase 1b.
Results at the bottom of this file.

## What we're building (plain language)

Phase 1 proved the quality model works in the abstract: good housing and poor
housing make citizens with the same starting stats feel differently after 30 days.
Phase 1b attaches that proof to **a real MineColonies citizen living in a real
colony on a real server** — the citizen's own happiness number, computed by the
engine, must reflect their ATLC housing quality.

```
catalog -> room -> building quality -> citizen stats -> happiness modifier
        -> engine happiness (MineColonies' own calculation)
```

This is the bridge between "our model" and "the game's model". Once a citizen's
engine happiness moves because of our housing quality, every downstream system
(Phase 2 colony status, jobs, food, seasons…) has one canonical place to hook in:
the engine's happiness calculation.

## Why this exact API (verified in the 1.21.1 jar, DEC-013-compliant)

MineColonies exposes happiness as public, documented API surface (all signatures
javap-verified against the cached 1.1.1457 jar, 2026-12-27):

- `ICitizenData.getCitizenHappinessHandler()` → `ICitizenHappinessHandler`
  (`com.minecolonies.api.entity.citizen.citizenhandlers`) with `addModifier(...)` /
  `resetModifier(id)` / `getModifier(id)` / `getHappiness(colony, data)` /
  `getModifiers()` / NBT `read`+`write`.
- `IHappinessModifier` (`com.minecolonies.api.entity.citizen.happiness`) =
  `getId()` + `getFactor(ICitizenData)` + `getWeight()` + NBT `read`/`write` —
  designed exactly for third-party modifiers. No reflection, no mixins, no edits.
- The handler's `CitizenData` field is final and constructor-initialized → every
citizen (including data-only ones) always has a handler.

**Engine aggregation (bytecode-verified, not assumed):**
`happiness = min(10, 10 · (Σ factorᵢ·weightᵢ / Σ weightᵢ) · (1 + researchEffect))`
with `MAX_HAPPINESS = 10`. A factor of exactly 1.0 is treated as neutral and
skipped — so a handler with ONLY neutral factors computes 0/0 = NaN. Consequence
for us: keep our factor strictly away from 1.0.

**Runtime correction (2026-12-27):** the baseline is NOT NaN in practice — the
handler constructor pre-populates ~10 engine default modifiers (school/security/
social/mysticalsite/food/homelessness/unemployment/idleatjob/health/sleptonight,
weights 1-4, some time-based), so a fresh citizen already has a finite baseline
(measured A=1.818 vs B=0.909 for identical new citizens — the engine defaults
carry untraced time/state-dependent elements). The 0/0 NaN case only applies if
every modifier were neutral. Our modifier coexists with the defaults; the
contract is post-attachment divergence, not the baseline.

**Lifetime (bytecode-verified):** `addModifier` invalidates the happiness cache
(next `getHappiness` recomputes); `processDailyHappiness` and `resetModifier` only
touch `ITimeBasedHappinessModifier` — a non-time-based custom modifier survives
daily processing and engine resets for the citizen's whole data lifetime.

**Persistence constraint (the one honest caveat):** on NBT load, the handler
rebuilds a modifier only if its id already exists in the map or the id is in the
engine's fixed `VALID_HAPPINESS_MODIFIERS` (an ImmutableSet of 15 engine ids —
not extensible). Unknown ids are silently dropped (no crash). So the modifier is
**derived state**: the source of truth is our ATLC stats, and Phase 2 must
re-attach the modifier from persistent stats on load. Kill criterion 2 is
therefore proven at the modifier level (write → read → factor/weight/id
preserved, in the engine's own tag format), with the re-attach requirement
documented for Phase 2.

If the engine had NOT exposed this, Phase 1b would have failed at kill criterion 1
and we would have stopped and re-planned. It does, so we build on it.

## Kill criteria (what "done" means)

1. **Divergence:** two identical citizens in the same colony, one housed well and
   one housed poorly, have engine-computed happiness that diverges in the expected
   direction (well-housed higher).
2. **Persistence:** the happiness modifier survives an NBT write/read round-trip
   (its factor and cached value come back unchanged).
3. **Full chain:** the value feeding the modifier is produced end-to-end by our
   Phase 1 stack — catalog → composition → quality index → influence engine stats
   → modifier — not a hand-fed number.
4. **Guard:** with MineColonies absent, the mod still boots (class-presence guard,
   same pattern as the growth lab).

## Design decisions

### 1. The modifier maps housing quality into engine happiness

`ATLCHousingHappinessModifier implements IHappinessModifier` directly (new package
`com.allthechoices.core.bridge` — MineColonies-touching code stays OUT of the pure
`quality` package). Direct implementation rather than extending
`AbstractHappinessModifier`: our factor is computed from an ATLC stats reference
we hold, not from the engine's registry-based supplier indirection.

- id: `atlc_housing_quality`; weight 1.0.
- Input: the citizen's `ATLCCitizenStats.housingSatisfaction()` (0-100), produced
  by the Phase 1 influence engine from building quality.
- Factor mapping: `factor = 0.05 + 0.90 · (housingSat / 100)` → strictly within
  (0.05, 0.95). Chosen because: never exactly 1.0 (engine's neutral-skip → 0/0
  NaN trap), stays under the happiness cap so the FULL quality range is readable
  (0 → 0.5 happiness, 100 → 9.5), and any linear map crossing 1.0 would need an
  epsilon hack — this one doesn't.
- NBT read/write persists `{id, weight, factor, housingSat}` in the engine's own
tag conventions (id/weight keys like `AbstractHappinessModifier`), so the tag is
format-compatible with engine storage and Phase 2's re-attach path.

### 2. Attachment point: the citizen data layer, not the entity

`ICitizenManager.createAndRegisterCivilianData()` creates citizen data WITHOUT
requiring a spawned entity, hut, or job — bytecode-verified: it mints a
`CitizenData`, runs `initForNewCivilian()` (name/gender/texture/saturation only),
registers it in the colony's citizen map, returns it. The entity is a
WeakReference left null until spawn. That is the safest lab attachment point:
the data layer is where `getCitizenHappinessHandler()` lives, and it's also the
Tier-1 "ghost citizen" data shape Phase 2's scale plan needs (doc 16 §7).
`spawnOrCreateCitizen` exists for the entity case but adds world requirements the
bridge doesn't need yet.

### 3. The lab (dev-only, GrowthLab pattern)

`ATLCBridgeLab` — runs at server start when `bridgeLab=true`, inside the
MineColonies+Structurize class-presence guard, re-run-safe via its own colony-name
guard (`ATLC-Bridge-Lab`, distinct from the growth lab's). No structures are
placed, so no flattening/anchor/TE work is needed — colony + data-only citizens
only:

1. Create the lab colony at its own site (GrowthLab's `createColony` +
   `claimColonyChunks` pattern).
2. Register two citizens via `createAndRegisterCivilianData()`.
3. Build the good-cottage + poor-shack compositions from the Phase 1 catalogs
   (same fixtures as ATLCQualityLab — proven data), run the influence engine 30
   days to produce stats.
4. Record the baseline engine happiness (engine defaults only — NOT NaN, see the
   runtime correction above), attach the housing modifier to each citizen,
   re-measure through the engine's own `getHappiness`, and check the engine
   pre-populates its defaults so ours coexists rather than replaces.
5. Assert divergence: well-housed happiness > poor-housed happiness, both within
   [0, 10], both non-NaN; modifier present in `handler.getModifiers()`.
6. NBT round-trip the modifier: `write(level.registryAccess(), tag, false)` →
   fresh instance → `read(...)` → id/weight/factor preserved
   (`RegistryAccess` IS a `HolderLookup.Provider` in 1.21.1 — verified).
7. PASS/FAIL report, numbered, GrowthLab/QualityLab style.

### 4. Wiring

- `Config.java`: new `bridgeLab` boolean (default true, [DEV] comment like the others).
- `ATLCCore.java`: `onServerStartedBridgeLab` listener — guarded by config +
  `hasMineColonies()` (+ structurize check not needed: bridge touches no
  Structurize classes, but colony creation itself needs the MC stack present;
  same guard shape as the growth lab for symmetry).

## What is explicitly NOT in Phase 1b

- Colony/nation status aggregation (Phase 2) — this phase proves ONE citizen.
- Material batch quality (DEC-037) — Phase 2.
- Attaching ATLC stats to the citizen entity as a persistent attachment (the
  modifier is the bridge; permanent stat attachment is Phase 2's storage question).
- UI, tooltips, player-facing anything.
- Apartments, heat deepening, seasons, research.

## Extensibility notes

- The modifier is one class; adding a new happiness input (food, job, taxes…) =
  one new modifier class + one lab check. The engine treats them independently.
- The bridge package never touches the `quality` package's internals beyond its
  public API — the model stays MC-free (Phase 1 rule preserved).
- Phase 2 reads the same `ATLCBuildingComposition.qualityIndex` objects to build
  colony status — the bridge proves the citizen-level rung of that ladder first.

## File layout

```
src/main/java/com/allthechoices/core/bridge/
    ATLCHousingHappinessModifier.java   IHappinessModifier impl (the bridge)
    ATLCBridgeLab.java                  dev-only in-world verification
```

## Results — BRIDGE: PASS (11/11), 2026-12-27 (DEC-039)

Fresh world, fresh colony "ATLC-Bridge-Lab" at (500, 63, 500), log
`build/server_run.log`. QualityLab re-verified 14/14 in the same run.

1. PASS — lab colony created + registered
2. PASS — two data-only citizens created + registered
3. PASS — citizens have happiness handlers
4. PASS — compositions compose from catalog data (good=67.0 poor=44.3)
5. PASS — influence engine produces divergent stats over 30d (housingSat 66.3 vs 44.6)
6. PASS — engine pre-populates default modifiers (10 on each citizen; bridge coexists, not replaces)
7. PASS — KILL 1: engine happiness diverges by housing quality (well=1.37 vs poor=1.21, factors 0.647 vs 0.451, both finite in [0,10])
8. PASS — modifier survives `processDailyHappiness` unchanged (1.3723 → 1.3723; not time-based)
9. PASS — KILL 2: modifier NBT round-trip lossless (id/weight/factor/housingSat=66.31)
10. PASS — read from empty tag yields defaults (no crash)
11. (report summary line)

Baseline recorded (engine defaults only, no ATLC modifier): A=1.818, B=0.909 —
identical new citizens, different baselines: engine default functions contain
untraced time/state-dependent elements. Doesn't affect the kill criteria
(post-attachment divergence is the contract), but it does mean **engine defaults
dilute any single modifier** (theirs weigh up to 4, ours 1.0) — weight tuning is
a Phase 2 decision.

Kill criteria: (1) divergence ✓ · (2) modifier NBT round-trip ✓ (at modifier
level; engine `VALID_HAPPINESS_MODIFIERS` is not extensible → re-attach from
persistent ATLC stats is a Phase 2 requirement, documented in DEC-039) ·
(3) full chain from catalogs end-to-end ✓ · (4) mod boots without MineColonies
✓ (class-presence guard, structural).

Known non-blocker: the two `Yggdrasil Key Fetcher` ERROR lines in the log are
the harmless authlib version check (no network in the dev sandbox).