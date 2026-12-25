# GDD: Minecraft: All the Little Choices
## 1. Core Vision & Pillars
- Setting: Multi-year, zero-magic realistic industrial & civilization progression (Medieval -> Far Future).
- World scale: No wireless teleportation. Physical logistics via Waterworks ships, Create trains,
  Create Aeronautics / Create: Aviate airships, and Creating Space rockets.
- Tech philosophy: Continuous capability curve (no rigid era walls). Parametric alloys/motors
  replace fixed voltage tiers.

## 2. Experience Goals (vs GTNH)
- Longer, but every era adds a NEW PLAY MODE, not just faster numbers.
- Two interlocking progression engines: tech (Create addons) and workforce (MineColonies citizens).
- Player arc: laborer -> foreman -> engineer -> industrialist -> civilization architect.

## 3. Core Mod Stack (1.21.1 NeoForge)
- Physics/sea/air/rail: Create, Create Aeronautics, Create Coasters, Create Locomotives,
  Sable, Waterworks, Create Aeronautics: Buoyancy Tweaks.
- Space & rocketry: Creating Space (contraption rockets, cryogenic propellants, flight schedules).
- Custom factories & parametric tech: Multiblocked2, KubeJS, KubeJS Data Component.
- Civilization & workforce: MineColonies + custom standalone NeoForge addon.

## 4. Custom Addon Systems (Java 21 + SavedData)
A. Parametric Metallurgy & Machinery — alloy smelting writes Data Components
   (tensile_strength, conductivity, thermal_limit, purity); components inherit stats;
   Multiblocked2 bays evaluate live component stats instead of voltage tiers.
B. Universal Realistic Properties Base Layer — injects mass, structural_strength,
   thermal_limit, aerodynamic_drag, material_fatigue across all Create-family blocks
   and contraption parts; affects assembly dynamics, weight distribution, stability,
   speed thresholds.
C. Modular Colony Segments & 9-Era x 7-Level Scaling — Core + Socket-Based Modular
   Segments (Structurize blueprints + JSON metadata); powered segments accept
   era-appropriate energy (Create SU -> FE -> High-Density Conduits).
D. Citizen Stats, Property Value & Generational Inheritance — attachments:
   Innovation, Morale/Burnout, Safety_Confidence, Experience_Log; children inherit
   weighted parent experience + innovation potential, modified by housing/schools.
E. Thread-Safe Background Simulation — physical entities near players (~60-100 cap);
   worker thread processes unloaded towns via immutable Snapshots -> Command Queue.
F. Building Design & Factory Scaling — segmented construction, structural support
   mechanics, mega-factory scaling, blueprint tool progression (Rough -> Good -> CAD ->
   scripted macro-construction), wall geometry physics (mesh-based, with fallback blocks).

## 5. New Gameplay Ideas
A. Engineering trade-offs & material fatigue (uniform realism layer; wind-tunnel testing
   via Create: Aviate; maintenance before structural failure).
B. Regional resource scarcity & shipping manifests (biome-uneven ores; supply lines via
   trains/airships).
C. Environmental impact & colony policies (pollution, safety, shift/taxation sliders ->
   Morale, Safety Confidence, Innovation).
D. Advanced citizen needs (food groups, sanitation, medicine, civic infrastructure;
   outbreaks/strikes if neglected).
E. Diegetic diagnostics (in-world gauges, stress meters, handhelds — no abstract UI).
F. Structural integrity & segmented construction (support frames; collapse risk).
G. Era-appropriate machine aesthetics (hand-driven lathe -> automated turbines).
