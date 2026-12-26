# License Audit — 2026-12-25
Every mod in the stack, its license, and what it means for us.
Verified via Modrinth API / GitHub API / raw LICENSE files.

## Master table
| Mod | Code license | Asset license | Modpack bundling | Notes |
|---|---|---|---|---|
| Sable | PolyForm Shield 1.0.0 | (same) | OK — but see noncompete below | THE unusual one |
| Create | MIT | All Rights Reserved | OK | assets = no texture/model reuse |
| Create Aeronautics + Create Simulated ("Simulated Project License") | MIT | All Rights Reserved | OK | one repo covers both |
| Create: Loconautics | MIT (code + data files: recipes/tags/loot) | All Rights Reserved (art AND lang files!) | OK w/ caveat | see Loconautics note below |
| Waterworks | All Rights Reserved | ARR | CHECK distribution rights | no public source |
| Sable: Physics Compat | All Rights Reserved | ARR | CHECK distribution rights | no public source |
| Creating Space | MIT | — | OK | |
| Multiblocked2 | LGPL-3.0-only | — | OK (unmodified) | |
| MineColonies | GPL-3.0 | — | OK (unmodified) | |
| Structurize | GPL-3.0 | — | OK (unmodified) | |
| Domum Ornamentum | GPL-3.0 | — | OK (unmodified; already in dev localRuntime 1.0.223-snapshot) | ldtteam — same team as MineColonies; VERIFIED 2026-12-26 |
| KubeJS | LGPL-3.0-only | — | OK | |
| Create: Rubberworks | MIT | — | OK | github.com/hadron13/Rubberworks |
| Create Coasters (blockninja124) | MIT | — | OK | |
| Create: Coasters Simulated | MIT | — | OK | no source listed |
| Create Aeronautics: Buoyancy Tweaks | MIT (Josh Reynolds) | — | OK | |
| Create: Aviate | ? (CurseForge-only, bot-blocked) | ? | ? | ACTION: check CF page manually |
| Create Aeronautic: Aviation (Charlies_) | ? | ? | ? | optional mod, low priority |
| Sable Cars | ? (CurseForge-only) | ? | ? | optional mod, low priority |
| Sable Photomancy | PolyForm Shield 1.0.0 | — | OK | per its CF description |

## The Sable "non-compete" explained (PolyForm Shield 1.0.0)
This is the goofy license you heard about. Full text: https://polyformproject.org/licenses/shield/1.0.0
What it ACTUALLY says:
1. You may do anything with Sable EXCEPT provide a product that competes with Sable
   (or with products the licensor offers using the software).
2. "Competing" is defined broadly: different interfaces/platforms still compete;
   free products compete; "practical substitute" definitely competes.
3. Redistribution (modpacks, jars, forks) requires shipping the license text +
   any "Required Notice:" lines.
4. Patent clause: if YOU sue Sable for patent infringement, your patent license ends.
5. Violation cure: 32 days from written notice to fix, else licenses end.
6. "New Products" clause: if ryanhcode later ships something that competes with YOUR
   product, you may keep using OLD Sable versions for your competing product, but
   never new ones. (Edge case; low risk for us.)

### What this means for us — VERDICT: SAFE
- Shipping a modpack containing Sable: permitted (not competing).
- Writing our own addon that DEPENDS on Sable (parametric metallurgy, colony
  segments, citizen stats, train compat): permitted — our addons are gameplay/civ
  mods, not a physics/sub-level library.
- What we must NEVER do: build a competing "moving contraption physics library"
  or resell/rebrand Sable as our own product.
- If we fork/modify Sable itself and redistribute: must include license + notices,
  and the fork must not compete. (Prefer: depend on Sable, don't fork it.)

## All Rights Reserved (ARR) mods — what it means
ARR = the author keeps all rights; no copying, modifying, or reusing.
Practical rules for us:
1. NEVER copy textures/models/lang from ARR mods into our addons or pack resources.
   (This includes Create + Aeronautics + Loconautics asset folders — their CODE is
   MIT, their ART is not.)
2. Bundling unmodified jars in a CurseForge/Modrinth modpack is the standard,
   expected use of those platforms — but for strictly-ARR mods (Waterworks,
   Sable: Physics Compat) we should confirm the author's distribution rights
   on their CurseForge page, or ask on Discord. ACTION ITEM.
3. Do not re-host their jars anywhere else (own website, mediafire, etc.).
4. Streaming/playing/recording: explicitly fine (Loconautics says so verbatim).

## Loconautics special note
Its ARR clause covers lang files too — so we cannot reuse their translations in
our own addon. Minor, but unusual; keep in mind for localization work.

## GPL/LGPL mods (MineColonies, Structurize, KubeJS, MBD2)
- Bundling UNMODIFIED copies in a modpack = aggregation, fully permitted.
- We must not close-source our mods by linking them into GPL code in a way that
  makes a derivative work. Our addons should depend on MineColonies via its API
  at runtime (separate jars) — standard practice, keeps our code under our license.
- If we ever patch MBD2/KubeJS code directly and redistribute, those patches stay
  LGPL/GPL. Prefer config/datapack/addon-jar approaches.

## Our own mods — license (DECIDED 2026-12-26, DEC-015)
- **GPL-3.0-only for all our addon code** — supersedes the earlier MIT recommendation (DEC-010).
  User directive: match MineColonies (verified GPL-3.0, as is Structurize — GitHub API 2026-12-26).
- Rationale: atlc_core compiles against MineColonies/Structurize public APIs; same-license =
  zero derivative-work debate. MIT mods (Create etc.) remain fine as runtime deps (MIT → GPL input OK).
- We own 100% of our assets — no ARR problems on our side.
- Files: LICENSE, gradle.properties (mod_license → neoforge.mods.toml), README — all updated 2026-12-26.
