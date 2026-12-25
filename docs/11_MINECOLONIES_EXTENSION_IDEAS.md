# 11. MINECOLONIES EXTENSION IDEAS (brainstorm 2026-12-25)
Status: BRAINSTORM — raw idea capture. Nothing here is a decision.
Everything below is implemented via our custom addon (atlc_core / future atlc_civ)
using MineColonies' citizen-attachment API + KubeJS event hooks + CC:Tweaked,
NOT by forking MineColonies.

## Why MineColonies alone is not enough
Native MC gives: 50+ jobs, building placement, citizen pathfinding, happiness,
courier delivery, raids, research. It does NOT give: realistic needs, life
stages, inheritance, policy, economy depth, commute physics, or offline sim.
That gap IS our modpack's civilization pillar.

## 1. Life stages & population (Spec D core)
- Child -> apprentice (job training) -> adult -> elder -> retirement
- Marriage/household formation; birthrate driven by housing quality + food security
- Death by: workplace accidents, disease, starvation, old age (NO resurrection;
  zero-magic realism). Death -> item inheritance + possible job succession by children.
- Personality traits: job affinity, social, risk tolerance -> where citizens thrive
- Population pressure: immigrants arrive via ships/trains when colony prospers (ties Era 3/4 logistics)

## 2. Needs & survival (GDD 5.D)
- Food GROUPS (grains/protein/produce/fat): variety = health; monoculture = deficiency events
- Housing quality tier -> morale, sickness resistance, innovation ceiling
- Sanitation: waste management, clean water; failures -> disease outbreaks (contagion sim, era-appropriate: miasma -> germ theory -> antibiotics)
- Medicine chain: herbs -> apothecary -> chemistry -> vaccines; hospitals staffed by trained citizens
- Seasonal clothing/heating (IF Serene Seasons adopted): winter = fuel demand spike -> realism pressure on heating industry

## 3. Work, shifts & morale (Spec D drivers)
- Per-citizen XP per job family (not just building levels): speed, quality, accident rate
- Quality output hook: high-skill worker -> better alloys/components (feeds Spec A parametric metallurgy!)
- Shift lengths & overtime via policy; burnout accumulates -> mistakes, accidents, strikes
- Strike event: morale below threshold -> work stoppage until policy concession (pay rise, shorter shifts, safety spend)
- Unemployment & job competition: layoffs create unrest; overwork creates burnout — the "little choices" loop

## 4. Policy & governance (GDD 5.C)
- Town Hall building with slider panels: taxes, shift length, safety budget,
  sanitation budget, rationing, immigration openness
- Sliders write to colony-wide modifiers; effects visible in morale/safety/innovation stats
- Era gate: policy depth grows (Era 2: foreman orders -> Era 3: town charter -> Era 7: automated governance via CC computers)
- KubeJS MineColonies Events = likely implementation hook (see 10_MOD_CANDIDATES.A)

## 5. Education & innovation (Spec D inheritance)
- School building: children educated -> inheritance bonus (Spec D: children inherit weighted parent experience + innovation)
- Universities: specialize citizens (engineer, doctor, agronomist) -> unlock era sub-levels
- Innovation stat: high-innovation citizens periodically generate research points/blueprints -> ties colony to tech progression (Era 6-9)
- Diegetic: research shows as in-world blueprints/patents on walls, not abstract UI (GDD 5.E)

## 6. Logistics & commuting (Spec G — greenlit by source dive)
- Citizens COMMUTE: pathfind to station, sit on Create seat in Loconautics car
  (SubLevelPassengers is entity-generic — citizens ride), arrive at workplace
- Commute time = fatigue + morale drain; long commutes -> housing-near-work policy pressure
- Station building + schedules: Loconautics schedules are CC-programmable (Schedule Lua API) -> timetables are an Era 7+ play mode
- Demand-driven production: colony requests (food, tools, materials) surface as manifests; player factories + SupplyLines-style bridges fulfill them (GDD 5.B)
- Warehouse automation: Create belts/chutes/trains feed colony stockpile via IDockable cargo API at stations

## 7. Diegetic diagnostics (GDD 5.E)
- Colony Dashboard block: analog gauges (morale, food stores, safety, innovation)
- JadeColonies tooltips for citizen state (job, skills, mood, needs)
- Era 7 handheld: CC-based tablet reading colony + train + factory telemetry
- Stress meters on machines/buildings (ties Spec F structural integrity)

## 8. Background sim (Spec E) — the hard technical piece
- Unloaded colonies tick via immutable Snapshots -> worker thread -> Command Queue
- What runs offline: food consumption, morale drift, birth/death, disease, production stubs
- Design rule: offline sim must be deterministic & cheap; heavy physics (trains, contraptions) stays near-player only
- Candidate mods as hooks: KubeJS MC Events (scripted), MC for ComputerCraft (data out)

## 9. Era-appropriate colony evolution (GDD 5.G, Spec C)
- Same functional building, era-skinned: medieval hall -> steam-era works -> modern plant -> future arcology
- Modular segments (Spec C): Core + Socket JSON schema; powered segments take era energy (SU -> FE -> HD conduits)
- Blueprint progression: rough sketch -> good -> CAD -> scripted macro-construction (GDD 4.F)

## Implementation priority sketch (for task tracker when promoted)
1. P0: Citizen stat attachments (Spec D) + KubeJS event hook verification
2. P0: Spec G train-commute spike (citizen on seat in car) — biggest unknown
3. P1: Food groups + housing quality morale loop (GDD 5.D minimal version)
4. P1: Policy sliders MVP (3 sliders: shifts, safety, sanitation)
5. P2: Life stages/inheritance; education; innovation->research
6. P2: Background sim architecture (Spec E)
7. P3: Diegetic diagnostics suite; era skins; macro-construction

## Cross-references
- GDD 4.A-F (addon systems), 5.B-E (gameplay ideas), 03_PROGRESSION.md (eras),
  06_ADDON_SPECS/{C,D,E,G}, 10_MOD_CANDIDATES.md (mods that accelerate each system)
