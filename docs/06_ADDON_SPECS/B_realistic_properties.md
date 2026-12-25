# Spec B: Universal Realistic Properties Base Layer
Status: DRAFT — biggest scope; may need splitting.
Injects: mass, structural_strength, thermal_limit, aerodynamic_drag, material_fatigue.
Applies to: all Create-family blocks + contraption parts.
Effects: assembly dynamics, weight distribution, stability under load, speed thresholds.
## Open questions
- Performance: per-block property lookup cost on large contraptions.
- Fallback behavior when a mod's block has no properties (default = vanilla-ish?)
- How does Create: Aviate read drag? API or config?
