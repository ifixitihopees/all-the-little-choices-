# 14 — LIVED-IN WORLD VISION + MOTHERSHIP ENDGAME

> Captured 2026-12-25 from user brainstorm. **Status: vision / north-star — deliberately NOT specced yet.**
> Scope-creep guard (same rule as doc 12): the Mothership does not get a full spec until we are
> two eras out in progression (doc 03). Until then it shapes direction only.

## The vision in one sentence

**A civilization that visibly runs itself** — you walk into a factory you (or your builders) made and
see workers actually working the machines; the trains and planes you built are *being used*; and all
of it scales toward the capstone: building a **Mothership** that demands resource transport between
planets and planet-based colonies.

## Why this matters (design rationale)

- This is the emotional payoff every system in the bible serves. GTNH's endgame is a tech tree;
  ours is **a living civilization** — then spaceflight.
- It makes DEC-014 (thousands of citizens) *meaningful*: the player SEES the scale, not just FPS numbers.
- It makes Spec E (background sim) meaningful: the city keeps living while you're away, and the
  return-home moment shows a world that moved on.
- It gives every era a "why": automation exists so citizens can live; logistics exist so the
civilization can grow; growth exists so the Mothership can be built.

## The pillars

### P1 — Visible labor
Citizens physically work: at job sites, at Create machines (staffed/operated), in fields, at builds.
Near the player (Tier 0 materialization, Spec E), work is *watchable*. Building/furniture quality
(doc 12) feeds worker morale/efficiency → a visible+mechanical feedback loop: nice workplaces =
happier, more productive citizens, and you can SEE it.
- Hooks: doc 11 (citizen stats/jobs), Spec E (materialization = the "walk in and see" moment),
  doc 12 (build quality effects).
- Constraint: DEC-013 — public APIs only. Worker-at-machine visuals must ride on existing Citizen/
  Create animation APIs, never mixins.

### P2 — Used infrastructure
Player-built transport gets USED by the simulation, not just admired:
- Trains (Spec G, Loconautics rider API) run schedules carrying commuting citizens & goods.
- Planes (Create: Aeronautics) fly supply/passenger routes — open question: NPC pilot AI (hard)
  vs. scheduled contraptions running fixed "air lines" (pragmatic first step).
- Docks/stations stay active: loading, unloading, waiting — the world breathes.
- Hooks: Spec G, Spec E (demand drives schedules), doc 11 (commuting).

### P3 — Legible supply chains
Resources visibly flow: mines → processing (Create) → construction sites / cities. Shortages and
booms are FELT: delayed builds, worker behavior changes, price effects. The player can read the
civilization's economy off the landscape.
- Hooks: Spec A (metallurgy quality), doc 12 (builds consume materials), Spec E (production sim).

### P4 (CAPSTONE) — The Mothership
The long-term endgame: build a **Mothership** requiring resource transport **between planets** and
**planet-based colonies**.
- Interplanetary logistics: orbital construction, huge resource campaigns, multi-colony coordination.
- Hooks: **Creating Space** (already in the mod list — planets/spaceflight), doc 03 far-future era,
  Spike A pipeline (a Mothership-scale procedural megastructure is exactly what runtime blueprints
  are FOR), Spec E (thousands of citizens = the workforce).
- Likely two stages: (a) buildable megastructure(s) on the ground/orbit via the procedural building
  pipeline, (b) the ship itself — Aeronautics vehicle? Creating Space vessel? Decide much later.

## Coherence story (how this packs together)

```
workers (doc 11/Spec E) ──operate──▶ machines (Create) ──output──▶ supply chains (P3)
      │                                                        │
      ▼                                                        ▼
commutes on YOUR trains/planes (P2, Spec G/Aeronautics)   cities grow (doc 12, Spike A blueprints)
      │                                                        │
      └────────────── scale toward ──────────────────▶ MOTHERSHIP (P4, Creating Space)
```

Every existing spec already points at this. Nothing here requires inventing a new game — it
requires the existing systems to be *visible and connected*.

## Open questions (parked, answered-in-time)

1. Worker-at-machine: machine-specific animations vs. reusing citizen work poses? (Check Create's
   operator/seat APIs + MC animation controllers — public API only.)
2. Plane routes: NPC pilot AI vs. scheduled contraption "air lines"? (Aeronautics already moves
   contraptions — can they run timetables?)
3. Interplanetary transport mechanics: Creating Space rockets? Portals? Custom? (Far future.)
4. Mothership as structure vs. vehicle vs. both-stage? (Far future.)
5. Does the Mothership need a *win state* (launch? arrival?) or is it an infinite campaign goal?

## Risks

- **Scope creep (HIGH if unmanaged):** the Mothership is a trap for early over-building. Guard:
  vision doc only; spec no sooner than two eras out; no assets/code until doc 03 era design starts.
- **Perf:** "visible labor" = Tier 0 entities near player → already capped (~60-100) by DEC-014;
  P1 must not blow the cap (batch/LOD workers at distance → ghosts).
- **DEC-013:** every P1/P2 visual must be provable via public API before it enters a spec.

## Next steps

- [x] Capture in bible (this doc + master index entry)
- [ ] Fold P1/P2 feasibility notes into Spec E / Spec G open questions as those specs evolve
- [ ] When doc 03 far-future era design starts: convert P4 into a proper spec (Mothership Campaign)
- [ ] Track "worker visibly at machine" as a candidate dev-env demo alongside the Spike A prototype
