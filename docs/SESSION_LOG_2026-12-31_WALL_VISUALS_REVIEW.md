# Session Log — 2026-12-31 — "I was unable to see it in world": wall-visuals review + repair

**Decision recorded:** DEC-058 (amends DEC-057's face mapping; closes the Stage 4 visual follow-ups)
**Asked:** user, after the DEC-057 build: *"i was unable to see it in world can you review how its
implmented and make sure it is the best way it can be"*

## What was actually wrong (five defects, one of them the whole answer)

### 1. The Showcase Yard only ever existed in the FIRST world of a JVM session
`ATLCWallShowcaseYard.ensureBuilt` carried `private static boolean built;` and returned early
whenever it was set. That flag is per-class-loader, not per-server, so in a dev client:

* world 1 → yard built (log line present);
* quit to title, make a **new world** → `built` is still true → **no yard at all**.

The user's own `runs/client/logs/latest.log` (30 Dec 14:09–14:11) shows exactly this:
the yard was built once at 14:09:42, then "New World (13)" and "New World (14)" started with no
yard line. Every "fresh world test" therefore landed in a world with no showcase.
**Fix:** the guard is gone; the yard rebuilds at every server start (idempotent — it clears its
own footprint first), exactly like `ATLCWearYard`. Verified across two consecutive dedicated
server starts on the same world (`floor Y=71` both times, `VERIFY PASS 74/74` both times).

### 2. The strata were on the wrong axis on the cut ends
The section texture is horizontal bands (cladding / framing / insulation / framing / interior).
That is correct for the **top** face (its V axis runs north→south) but wrong for the **end**
faces (east/west), which span Y and Z: default UVs stacked the bands top-to-bottom, so a wall's
cut end read "layered like a cake" and did **not** line up with the top face at the corner — and
the corner is the one place the user specifically wants to see the layers.
**Fix:** face `rotation` 90 on `east`, 270 on `west` (vanilla `BlockFaceUV` rotation), and the
bottom face's UVs flipped so its band order matches the top. The cladding band now sits on the
outer edge of every section face, at every facing.

This could not be seen in a JSON diff, so it was **proven mechanically**: `tools/verify_wall_visuals.py`
mirrors the vanilla baker — `FaceInfo` vertex order and `BlockFaceUV.getU/getV/getShiftedIndex`
read out of the 1.21.1 decompiled sources, plus the blockstate `y` rotation — and asserts, per
blockstate variant, which world edge each face's cladding band touches. Against the DEC-057
assets it reported **252 failures**; against the regenerated assets it reports **PASS on all 84
variants**. It also writes a cube-net PNG preview (`tools/generator/output/wall_preview_*.png`)
so a human can see the same thing without launching a client.

### 3. Placement was wired to `Item.use`, which vanilla never calls for a block click
`ATLCWallSegmentItem` overrode only `use()`. Reading the 1.21.1 sources: a click on a block goes
`ServerPlayerGameMode.useItemOn` → `ItemStack.useOn`; `use()` is the *empty-air* path (the client
only reaches `gameMode.useItem` after `useItemOn` returns PASS). The handler therefore depended on
an accidental fall-through and re-raytraced the target server-side instead of using the click it
was answering. **Fix:** `useOn(UseOnContext)` — clicked block, face and hand come from the click;
the target is checked for `canBeReplaced()` and world bounds; the facing comes from the clicked
face (a horizontal click puts the cell on the player's side, so that side is the outside; a
top/bottom click faces away from the player). The placement itself is now the pure
`ATLCWallSegmentItem.placeSegment(...)`, so it can be driven by a lab.

`ATLCWallSegmentCraftingLab` claimed to test "placement handler logic" but only tested crafting —
which is why a handler that could not fire stayed in the tree. It now places a crafted segment
in the world through that same method and reads the block, the BE and the **blockstate** back:
**6 new checks, 21/21 green**, and it cleans up after itself.

### 4. `static` "already built" state is a landmine for dev demos (see 1) — and the ground scan
A second, related drift: the yard's new ground scan read the yard's *own* previous walls as
terrain, so a restart climbed three blocks (first restart landed at `floor Y=79` instead of 76).
The scan now skips the composite wall block (plus leaves/logs, so a tree cannot lift the yard).

### 5. Both wall labs still asserted "the composite wall has ZERO blockstate properties"
True until DEC-056/057, and the reason the Stage 2 save/load run started reporting **36/36
mismatches** (the world correctly carries `exterior=gray_concrete,facing=north` derived from the
BE; the blueprint carries the default variant). Added
`ATLCCompositeWall.matchesBlueprintState(world, blueprint)` — block identity, with the render
properties excluded explicitly — and used it in `ATLCWallAssemblyLab` and
`ATLCCompositeWallSpikeLab`. Stage 2 run 2 is back to **PASS 19/19**.

## Also improved

* **`/atlc_wall_yard`** (`ATLCWallYardCommand`): rebuilds the yard, teleports the player onto the
  walkway in front of the cutaway run (yaw 180, pitch 28) and says what to look at. The coords in
  the server log were not a usable answer to "I couldn't see it".
* **A 1-tall cutaway run** in the yard: a 3-tall wall's top face is above eye height, so the
  strata were only visible at ends/corners. One course is short enough to look down onto, which
  is what the teleport puts you in front of.
* **The yard verifies itself**: after building it reads every cell back and logs
  `VERIFY PASS — 74/74 cells render their stamped layer stack` (block, exterior, facing, BE
  stack). A yard that silently failed to build is exactly what went wrong this round.
* **`facing` is now vanilla's `BlockStateProperties.HORIZONTAL_FACING`** (`Direction`) instead of a
  private enum — identical blockstate JSON, standard property for blueprints/tools/other mods.
* The yard's layout no longer paves a 34x9 slab: it clears and floors just the runs, the walkway
  and the corner arm, and fills a plinth under the floor where the ground is lower.
* Dropped the yard's unused `ATLCCatalogs` load and its "worn" run (batch/integrity are not
  rendered, so it demonstrated nothing visually — replaced by the cutaway).

## Known limitation (documented, not fixed)

The cross-section is a **schematic**: five canonical bands (cladding / framing / insulation /
framing / interior) in DEC-054 role order, identical for every cell. It is not a literal slice of
that cell's stack (a 1-layer mud wall still shows framing + insulation), and the inner face is a
generic plaster lining rather than the innermost layer's material. Doing it properly needs the
BE layer to carry its DEC-055 **role** and either per-stack band textures or a BER — follow-on.
The outer face *is* the real material texture (21 catalog materials, data-driven).

## Runtime proof (fresh world, dedicated server; two starts)

| Check | Result |
|---|---|
| `ATLCWallShowcaseYard` self-verify | **74/74 cells** (start 1 and start 2, same floor Y) |
| `ATLCWallSegmentCraftingLab` | **21/21** (was 15/15; +6 placement checks) |
| `ATLCWallAssemblyLab` run 1 / run 2 | **25/25** / **19/19** (was 18/19) |
| `ATLCCompositeWallSpikeLab` run 1 / run 2 | **10/10** / **4/4** |
| `ATLCCutterCraftLab` | 4/4 |
| `ATLCWallStage4Lab` | 3/3 |
| `ATLCArchitectsTableLab` | 31/31 |
| `ATLCWearLab` / `ATLCDOReconLab` / `ATLCDOBlockSanityLab` | 10/10 / 14/14 / 44/44 |
| `ATLCQualityLab` / `ATLCBridgeLab` / `ATLCStatusLab` / `ATLCBatchLab` / `ATLCWallSegmentLab` / `ATLCWallLedgerIntegrationLab` | 14/14 / 11/11 / 22/22 / 9/9 / 11/11 / 10/10 |
| `tools/verify_wall_visuals.py` | PASS on all 84 variants (was 252 failures) |

## NOT proven — still the user's eyeball

Server logs cannot prove anything visual, and this sandbox has no display. What is now proven is
that the yard exists in every world, that its blockstates carry the right exterior+facing, and
that the face orientation is correct per the vanilla baker's own math. What still needs a human:

```
./gradlew runClient
/atlc_wall_yard
```
Expect: cladding texture facing you on runs 1 and 3, plaster facing you on run 2 (brick on its far
side), the 5-band cross-section on top of the 1-tall cutaway, and the same bands on the end faces
and around the L corner.

## What's next

- **Immediate next task:** user client eyeball (above). Then DEC-053's angles/slopes follow-on.
- **Open follow-ons (carried):** schema of the cross-section from real layer roles (above);
  the cutter's `wall_segment` still lacks an in-game "what's in this segment" tooltip beyond the
  lang line; composite wall drops nothing when broken (`noLootTable` — deliberate for dev, worth a
  loot table / segment return before builders use it for real).
- **Files to review:** `tools/gen_wall_visuals.py`, `tools/verify_wall_visuals.py`,
  `ATLCWallShowcaseYard.java`, `ATLCWallSegmentItem.java`, `ATLCCompositeWall.java`.

## Commits

- `f07a7f7` — [Phase 3D Stage 4] Wall visuals review — the yard only ever built in the first world (DEC-058)
- CI: on GitHub Actions `build.yml` (gradle build). Local: `./gradlew build` BUILD SUCCESSFUL;
  `tools/verify_wall_visuals.py` PASS on all 84 variants.
