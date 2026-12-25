# Spec F: Building Design & Factory Scaling
Status: DRAFT
- Segmented construction + structural support (load limits, foundation depth, collapse warnings).
- Mega-factory scaling with customizable bay segments.
- Blueprint tool tiers: Rough -> Good -> Early Computers (CAD) -> Late (scripted macro).
- Wall geometry physics: mesh-based non-grid walls (major challenge; fallback blocks needed
  for citizen pathfinding).
## Open questions
- Structural solver: simple support-graph vs full FEM? (recommend support-graph first)
- Mesh wall feasibility spike: prototype before committing.
