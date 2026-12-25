# Spec A: Parametric Metallurgy & Machinery
Status: DRAFT
## Data components written by alloy smelting
tensile_strength, conductivity, thermal_limit, purity (floats, KubeJS Data Component)
## Inheritance
Components (rods, coils, motors) inherit + transform parent stats (formulas TBD).
## Consumers
Multiblocked2 bays evaluate live component stats instead of voltage tiers.
## Open questions
- Formula: how do stats combine in alloys? (weighted average? penalty terms?)
- Fatigue accumulation model (uses per-tick stress? cycles?)
- How do Create parts expose/accept data components?
