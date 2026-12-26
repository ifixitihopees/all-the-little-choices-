# Spec H: Mega-Structure Assembly (rocket factories, gantry cranes)
Status: STUB — drafted 2026-12-26 from user question ("a factory that assembles rockets
and is thus absolutely massive... custom physics-based gantry crane, either prebuilt or
let users design them era-dependent... custom or prebuilt cars, designed by hand or with
era-dependent tools"). Sequenced Era 6-7, AFTER the room-system MVP. DEC-027.

## Scope
Buildings/factories that exceed room-graph scale (Spec C addendum 2 "scale ceiling"):
rocket assembly halls, orbital scaffolds, arcology megaprojects (doc 14 P4 ties in).

## Mechanism sketch
- One tier ABOVE rooms: a mega-structure = a multi-segment SITE (Spec C coarse tier)
  assembled part-by-part via an assembly queue, not a single builder work order.
- Gantry cranes — two flavors (user's exact ask):
  a) PREBUILT era kits: rail-mounted steam crane (Era 2-4) -> electric overhead crane
     (Era 6+) — addon-provided blocks, era-gated catalog (soft-era, DEC-019).
  b) USER-DESIGN contraptions: Aeronautics/Sable physics cranes + custom cars/trolleys
     on player-built rails; hand-designed OR generated from era-dependent tools
     (doc 12 section 6b: contraption-erected mega-structures as Era 6-7 play mode).
     Train-canon outcome (DEC-017 test matrix) also informs gantry-car tech.
- Assembly loop: parts delivered by logistics (Spec G / SupplyLines, DEC-016) ->
  crane places part -> structural check (Spec F load path) -> next part queued.

## Perf guardrails (DEC-014 / DEC-022)
- Physics cranes = Tier-0 (near player only, cap respected).
- Distant mega-builds advance via scripted assembly queue (Spec E), calibrated per
  DEC-022 (far script validated against real sim results).

## Open questions
- Part granularity: contraption chunk vs large composite blocks vs Multiblocked2 bays?
- Crane capacity/counterweight physics vs Sable mass (Spec B)?
- Failure modes: crane collapse = Spec F staged collapse + casualty model (Spec D)?
- Multi-colony coordination: who owns/finances a shared mega-build site?
- Era-dependent "design tools": schematic templates the player fills in (CAD-ish,
  GDD 4.F) vs freeform contraption building? (Both? Era-gated?)

## Prereqs
- Aeronautics contraption scaffold test in dev world (existing tracker task)
- Spec F load-path model; Spec C segment schema; Spec E assembly-queue design
