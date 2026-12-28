# VISION & ARCHITECTURE — the real plan (2026-12-27)

Status: VISION + EXECUTION PLAN. Written after a full re-think session (user felt
the 2026-12-25..27 sprint was too rushed; this doc supersedes the *process*, not the
decisions — DEC-001..034 all still stand unless noted). This is the single source of
truth for "how it all fits together" and the order we build it in.

Resume rule: read this doc + 00_MASTER_INDEX.md. This is the plan; the phase list at
the bottom is what "execute this" points at.

---

## 1. The thesis (in one paragraph)

GTNH's length, but no magic and the colony is the protagonist. You play an alien who
knows Earth is going to be invaded. The workers are survivors of a devastated world.
Every little choice — what material to build with, which builder to train, how much
to push the military, whether to hide a colony, whether to trust the Organization —
has a cost, and the costs compound through citizens into the nation. The name of the
project is the design: **all the little choices add up.**

## 2. Design pillars (locked for now)

1. **Zero-magic realism** (DEC-002). Physics, materials, heat, labor.
2. **Workers make the world turn.** Labor is the unit of everything. Citizens have
   stats; stats come from the little choices; buildings/factories run because
   trained people run them. Expansion is done by people, not by magic menus.
3. **Educational cost transparency.** The game should teach, at a deeper level, the
   real cost of things: material costs, thermal losses, labor hours, supply chains.
   Legible systems, visible consequences (doc 14 vision, now a pillar).
4. **Every choice has a cost.** No free lunch, no best-escape. Military vs morale,
   speed vs trust, hidden vs connected — the tension IS the gameplay.
5. **Lived-in world.** Trains carrying actual workers, planes, power plants staffed
   on rotation, factories you designed that keep running and expanding. (Doc 14.)
6. **Public APIs only, no mixins** (DEC-013). Still true. Java-heavy is fine;
   invasive is not.

## 3. Narrative frame (story = systems)

The story is **systemic, not scripted**. No cutscene-driven drama; the numbers tell
the story. Narrative pressure manifests as global metrics and policy axes:

- **The invasion clock.** You know Earth will be invaded (you're the alien). Workers
  survived a devastated world — they know what happens when you're unprepared. This
  is the soft timer behind every military-vs-happiness choice.
- **Military vs morale.** Push military → stronger defense, unhappier citizens,
  less labor productivity. Don't → happy, productive, but possibly not ready in time.
- **Hidden colony.** Found a secret colony to build military capability away from
  the others — but hiding means less radio/internet infrastructure → slower knowledge
  spread → research bottleneck. The Organization may or may not find out.
- **Education vs trust.** Invest in education → faster advancement, but trust issues
  (the Organization watching? citizens dependent on you?).
- **The Organization isn't the good guy** (hinted along the way). Late-game reveal
  forces an alignment choice: stay aligned (do their military priorities) or go
  independent (colony ships = civilian evacuation, your priorities).
- **Endgame direction diverges:** colony ships (evacuate the workers — the people
  you've lived with through every choice) vs military ships (the Organization's
  fight). The cascade you built decides whether you *can* afford either.

Design rule: every narrative axis above must map to a measurable national metric or
policy slider. If a story beat can't be expressed as numbers changing, it's a
cutscene — we don't do those (v1).

## 4. The big cascade (the core architecture)

```mermaid
graph TD
    A[Little choices: materials, furniture, builder skills, research, policy] --> B[Room stats: quality, furniture, heat, comfort]
    B --> C[Building quality index]
    C --> D[Citizen stats: morale, skills, health, housing satisfaction]
    D --> E[Colony status: quality of life, productivity]
    E --> F[Nation status: standard of living, industry, knowledge, infrastructure, reach]
    F --> G[Advancement: research + demonstrated national capability]
    G --> H[New possibilities: materials, building types, colonies, ships]
    H --> A
```

**A building is not an object — it's an aggregation.** Rooms are segments with
their own stats (quality, furniture, materials, heat). The building's tier/quality
is computed from its rooms, not authored. Buildings feed citizens; citizens feed
colony status; colonies feed nation status; nation status gates advancement.

**Advancement = Option 2 (national capability), locked.** Era/progression is gated
by demonstrated national capability (research + infrastructure + standard of living
sustained), NOT by building count. Better buildings improve standard of living and
unlock sophistication *within* an era; they don't skip eras. (Supersedes the
building-driven-era question from earlier brainstorm; DEC-019 soft-era style.)

## 5. System catalog (everything on the table, with status)

| System | What it is | Status |
|---|---|---|
| **Room/building quality model** | Rooms = segments w/ stats; building quality = f(rooms, furniture, materials, heat). Java data model, runtime composition. | VISION → Phase 1 |
| **Citizen stats** | Core stats (health, morale, skills) *influenced* by many little things (housing, food, work quality, seasons). Small core, many inputs. | VISION → Phase 1 |
| **Builder skill tracks** | Separate skills: bricklaying, woodwork, (later: metalwork, etc.). Training raises capability. Research gates materials (concrete needs research; then better insulation). | VISION → Phase 2 |
| **Heat/thermal sim** | Per-room heat stats: insulation (R/U from wall assemblies), volume vs heat, heat sources, seasons (DEC-020). Already prototyped in Python; must become Java + real blocks. | PARTIAL (python) → Phase 1/3 |
| **Apartments / vertical density** | Multi-story residential; per-floor heating zones, vertical sockets (DEC-027). Must "work well" — user emphasis. | VISION → Phase 3 |
| **Room-definition tool** | Player marks out what rooms are in-world with a tool; system checks the result against criteria (supports, heat, exits, sockets) and approves/renovates/rejects with reasons. = DEC-026 MANUAL mode as a game mechanic; criteria engine shared with validator/generator logic, moved into Java. | VISION → Phase 3 |
| **Generational stats** | Citizen stats influence children (Spec D inheritance); schooling can break cycles of disadvantage but costs present trust/morale. Another every-choice-has-a-cost loop. | VISION → Phase 2/4 |
| **Dual research system** | Massive tree, but not fixed-order: pick specific things + spend focus points. Universities = parallel capacity; more universities = more simultaneous focus. | VISION → Phase 4 |
| **Worker training & expansion** | The killer feature: build one chemical reactor once, train workers on it; trained workers can replicate/expand it within capacity limits (workers, materials, space). Expansion speed = trained labor. | VISION → Phase 4 |
| **Criteria-defined machines & factories** (DEC-046) | Machines/assemblies defined by FUNCTIONAL CRITERIA, not fixed shape — a machine is a machine when it meets its criteria, like a house when it has its rooms; the player assembles the physical form and the system approves/rejects with reasons (reuses the room-definition criteria engine, DEC-035). One machine type = thousands of forms. Physical 3D manufacturing on Create belts/tables; real-world process chains (motor → lathe/winding/magnets); parametric sizes + gearboxes. NO standard multiblocks (break realism). Designed by hand or era-tools (blueprint→CAD-ish). | VISION → Phase 5 |
| **Nation status** | Aggregate metrics: standard of living, industrial capacity, knowledge, infrastructure, reach (colonies incl. other planets). | VISION → Phase 2 |
| **Narrative/policy axes** | Military vs morale, hidden colonies, education vs trust, Organization alignment. All expressed as metrics/sliders (section 3). | VISION → Phase 6 |
| **Enemies/conflict** | Era-adaptive (DEC-019). Designed as a *stress test on the cascade*: raids target supply chains, not just walls. Additive; decide shape later. | VISION → deferred |
| **Multiplayer (shared colony)** | Two+ players share a colony: shared worker pools, shared buildings, server-authoritative sim. Hardest constraint; forces the same data-first architecture as perf (section 7). | CONSTRAINT → Phase 5 hardening |
| **Interplanetary colonies** | Endgame reach: other planets = new regions w/ own status; harsher thermal environments; shipping between worlds. Mothership (doc 14) = ultimate national project. Anticipated in architecture, specced 2 eras out (DEC-024). | VISION → deferred |
| **Lived-in infrastructure** | Trains carrying workers (Spec G), planes, shuttles; power plants w/ worker rotation supplying areas. | VISION → Phase 5+ |
| **Mega projects** | Spec H (rocket factories, gantry cranes). Explicitly NOT yet; architecture must anticipate them additively. | DEFERRED (user directive) |
| **Material batch quality** (DEC-037) | Produced stacks carry quality (0-100) from worker skill + tools + facility + era tech; catalog defines the type, the stack carries the batch. Buildings consume it → room quality. Generalizes DEC-028 to all production; Spec A metallurgy builds on it. | VISION → Phase 2 |
| **Layered physical walls** (DEC-037) | Walls physically show exterior insulation + interior finish (data layers already exist in Phase 1 model). Options: DO framed blocks / two-block shell / custom layered block + inspector tooltip. | VISION → Phase 3 |
| **Visible labor** (DEC-037) | "Seeing the bricklayer lay bricks": construction is native block-by-block in MC; enhance with scaffolding/progression feel + quality legible in the finished wall. | VISION → lived-in phase |
| **The Architect's Table** (DEC-038) | Custom MineColonies building: citizen visibly shapes blocks at a table over time (not instant GUI transform); produces layered-wall components + shaped stock; worker skill sets output batch quality. DO's cutter = player fast-path. Native DO automation already exists in MC (`ArchitectsCutterCraftingType`) — verify first. | VISION → Phase 3 |

## 5a. The material quality chain (DEC-037 — Phase 2 input)

```
worker skill (bricklaying/woodwork/…)  ─┐
tool quality                            ├─→ batch quality (0-100) on the produced stack
facility/workshop quality               │        ↓
era tech available                      ┘   buildings consume batch quality
                                                    ↓
                                     room quality → citizen stats → colony → nation
```

Rules locked in DEC-037:
1. **Catalog vs stack**: materials.json defines what a material IS (k-value, physical
   block, era). Batch quality lives ON THE ITEM STACK (data component, Spec A style) —
   two stacks of "bricks" can differ in quality. Never in the catalog.
2. **Labor is the driver**: skill level + tools + facility + era tech produce the
   batch quality. Skilled labor = better materials = better buildings = happier
   citizens. The loop the whole project is named for.
3. **Metallurgy rides this layer** (Spec A, Phase 4): iron + carbon control →
   cast/wrought/steel with live tensile/purity stats; smith skill + forge quality
   affect purity/consistency. Consumers read live stats, never fixed tiers.
4. **Legibility** (educational pillar): batch quality must be VISIBLE to players —
   tooltip/inspector first; later, quality legible in finished walls (DEC-037 §3).
5. **Layered physical walls** (Phase 3): exterior insulation + interior finish shown
   physically, not just as data. Cheapest options first: DO framed blocks or a
   two-block shell; custom layered block only if needed. Phase 1's WallLayer data
   (R=Σt/k) is already the physics underneath.
6. **The Architect's Table** (DEC-038, Phase 3): the production point where visible
   labor happens — a citizen shapes blocks at a table over time, their skill sets the
   batch quality, and the output feeds layered-wall construction. MineColonies' native
   DO automation (ArchitectsCutterCraftingType) is verified in the jar; the dev-world
   check of what crafters actually do with it is the first task of that spec.

## 6. Dependency order (what to build in what order)

```mermaid
graph TD
    A[Phase 1: citizen stats + room/building quality in Java] --> B[Phase 2: colony + nation status, builder skills]
    B --> C[Phase 3: advanced housing - apartments, heat deepening]
    C --> D[Phase 4: dual research + universities]
    A --> E[Phase 4: worker training + expansion]
    D --> F[Phase 5: modular factories + complex chains]
    E --> F
    B --> G[Phase 5: multiplayer-ready server sim + perf budgets]
    F --> H[Phase 6: narrative axes, policy sliders]
    B --> I[Deferred: enemies as cascade stress-test]
    F --> J[Phase 7: lived-in world - trains, planes, power rotation]
```

Root = citizen stats + building quality. Everything hangs off it, including
multiplayer (server-authoritative sim) and perf budgets (same architecture).

## 7. Performance budgets (explicit constraints, not hopes)

Everything above has a tick cost. We design against numbers:

| Budget | Target | Basis |
|---|---|---|
| Citizen stat tick (Tier 1 ghost) | ≤ 0.5 ms/tick per 10k citizens | Spike B: 10k ghosts = 0.22 ms/tick (data only). Java objects/attachments unmeasured → re-measure in Phase 1. |
| Building quality recalc | Event-driven, never per-tick; cache + invalidate on room change | New rule |
| Background colony tick (Tier 2) | ≤ 1 ms/tick per unloaded colony | Spec E design goal |
| Worker training/expansion checks | Amortized; expansion is a work-order queue, not a scan | New rule |
| Physical entities (Tier 0) | Hard cap ~100 near player | DEC-014 |

**Rule:** no feature ships without a stated budget. If a system can't state its
tick cost, it's not designed yet.

**Multiplayer note:** server-authoritative, data-first sim is required for both
multiplayer AND performance. One architecture solves both. MineColonies is
single-player-shaped; our layer must not assume a single client owns colony state.

## 8. What happens to the existing work

- **KEEP (proven, reusable):** Spike A runtime blueprints (round-trip PASS), Spike B
  ghost-citizen numbers, DEC-033/034 Growing Croft in-world proof (tier substitution
  via filename works — keep as the *tier mechanism*), DEC-012/013/014 constraints,
  schemas (room/face_grid/wall_assembly/roof/support/zone) as the *data vocabulary*.
- **DEMote to dev tools:** Python generator + viewers become prototyping/visualization
  tools, NOT the shipping pipeline. Buildings live in Java at runtime.
- **REPLACE:** the "static jar blueprint files as the product" approach. Runtime
  composition is the product; baked files are a fallback/export format only.
- **THE AIR PROBLEM** (`atlc:` design tokens → AIR): resolved by the architecture
  change — design tokens become Java-registered material data with a physical block
  mapping at placement time (design owns identity, world owns runtime state, per
  DEC-034). No more unregistered tokens in blueprints.

## 9. Open questions — ANSWERED 2026-12-27 (user session 2)

1. **Citizen stats depth:** ✅ CONFIRMED — small core set + more stats added on top;
   stats must influence children (see Generational Stats in §5); schooling lessens
   inherited disadvantage but risks trust.
2. **Nation scope:** (restated for user, pending final confirm) single nation v1,
   Organization = political/narrative pressure, not a simulated rival nation.
   Leaning yes; cheap + story works without rival sims.
3. **Multiplayer timing:** ✅ CONFIRMED LATER — user: MineColonies has multiplayer
   built in, so we don't fight it; our layer must not block it (server-authoritative
   data-first sim still required for perf anyway).
4. **Enemy shape:** (restated for user, deferred anyway) raids target supply chains
   + infrastructure, scaled to nation's actual development. Decide before Phase 6.
5. **Java division of labor:** ✅ CONFIRMED — user does not code and will not;
   **agent writes ALL Java**, user directs + reviews in plain language (game terms,
   not code terms). Plans must stay phased + kill-criteria'd: thousands of ideas,
   one built at a time. (DEC-035.)

## 10. Execution plan (what "execute this" points at)

**Phase 1 — Vertical slice: quality model in Java (the root).**
Runtime room→building→citizen chain for ONE building type, single-player, local.
Java data model (Room, BuildingComposition, QualityIndex, CitizenStats minimal
slice), one real building composed at runtime and placed via the proven MineColonies
pipeline (ATLCGrowthLab = reference). Kill criteria: a room's stats visibly change a
citizen's stats in-world. Re-measure ghost-citizen cost with real attachments
(tracker task DEC-021a folds in here).

**Phase 2 — Status + skills.** Colony status aggregation, nation status metrics,
builder skill tracks (bricklaying/woodwork), research-gated materials.

**Phase 3 — Housing depth.** Apartments/vertical density, heat sim deepening
(seasons, per-floor zones), per-room state (DEC-027).

**Phase 4 — Research + workforce.** Dual research system (focus points, universities),
worker training + replication/expansion mechanics.

**Phase 5 — Industry + scale.** Criteria-defined machines & factories (DEC-046 —
no standard multiblocks; machines recognized by functional criteria like rooms),
factory design tools, multiplayer-ready server sim hardening, perf budget enforcement.

**Phase 6 — Narrative.** Policy axes (military/morale, hidden colonies, education/
trust), Organization storyline hooks, alignment endgame.

**Phase 7 — Lived-in world.** Worker-commuting trains (Spec G spike first), power
plant rotation, visible supply chains.

**Deferred (architecture anticipates, do not build):** enemies, interplanetary,
Mothership, mega projects (Spec H).

Each phase gets its own detailed spec (in 06_ADDON_SPECS/ or a new
07_PHASE_SPECS/) written *at the start of that phase* — one deep spec at a time,
never eight shallow ones. That's the lesson from the rush.