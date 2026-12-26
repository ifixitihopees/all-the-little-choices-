# 10. MOD CANDIDATES (researched 2026-12-25)
Status: IDEAS — NOT yet verified or added. Verify each on CurseForge/Modrinth
(page, license, last update, 1.21.1 NeoForge file) before promoting to 02_MOD_LIST.md.

## A. Civilization / MineColonies ecosystem (from community addon list, May 2026 — verify each)
| Mod | DLs | What it gives us | Maps to | Risk |
|---|---|---|---|---|
| SupplyLines | 21K | Bridges MineColonies demand with Create production | GDD 5.B shipping manifests, Spec G logistics | Low — small mod, check API stability |
| Trade Post | 124K | Economy, Marketplace, TRAIN STATION building, Outposts | Era 3 trade networks, colony economy | Medium — big feature surface; test with our era gating |
| Spice of MC Life: Carrot | 122K | Citizens gain hearts from varied diet | GDD 5.D food groups | Low — but we may want our own nutrition model instead |
| Compatibility Addon | 2.2M | Cross-mod recipes, new jobs (Gunner, Orchardist, Butcher) | Food-chain jobs (butcher/orchardist = food groups) | Low |
| KubeJS MineColonies Events | 740 | React to colony events from KubeJS | Spec D/E hooks (morale, policy, background sim) | Low — KEY integration glue for us |
| MC for ComputerCraft | 2.3M | CC peripheral exposing colony data | Era 7 computer age; pairs with Loconautics CC schedules | Low |
| Pathfinding Edition | 258K | Citizen pathfinding fixes | Spec G commuting (citizens must actually reach stations) | Low |
| JadeColonies | 4.8M | Jade tooltips for colony/citizens | GDD 5.E diegetic diagnostics | Low |
| SmallColonies | 732K | Compact blueprint set | Spec C modular segments (space-efficient builds) | Low — style choice |
| Cozy Apartments | 14.5K | 5-wide apartment buildings | Spec C dense housing, housing-quality morale | Low |
| MineColonies Tweaks | 2.6M | Citizen tools, config options | General QoL | Low |
| Create: Colony Logistics | 16K | Create logistics for colony transport | Spec G supply lines | Medium — overlaps with SupplyLines; pick one |
| MineColoniesXCreateMod | 6.4K | Links Create stock networks to MC delivery | Spec G supply lines | Medium — same overlap |
| ColonyRank | 901 | Colony progression ranking | Era tracking (maybe redundant with our sub-levels) | Low |
| Disable Abandoned Structures | 25K | Stops MC worldgen ruined towns | World cleanliness for realism | Low |
| Domum Ornamentum (DO) | 59.2M (CF) | Combinatorial ornamental blocks: **Architect's Cutter** (main + ≤2 support materials) → framed blocks, **shingles (roofs)**, pillars, doors, lights; 16M+ combos; MineColonies crafters learn DO recipes (Sawmill→wood, Stonemason→stone); compat tags let other mods' blocks join | Spec C roof/wall material variety = **physical stand-ins for `atlc:` design materials**; Era 1-2 crafter progression (DEC-028 quality chains) | **Low — VERIFIED 2026-12-26:** GPL-3.0 (ldtteam, same team as MineColonies/Structurize); v1.21.1-1.0.231 on GitHub; **already in our dev `localRuntime` (1.0.223-snapshot)**. User interest: "fancy roof blocks with some table". PROMOTE decision: user. **Note (DEC-032):** DO blocks are full cubes — angled roof geometry currently comes from vanilla stair skins (thatch→spruce_stairs etc.); DO (or Macaw's Roofs) still needed for design-pure `atlc:` angled variants when we close the physical-mapping P0 |
| The Hordes Addon | 32K | Moves horde spawns away from colony | Zero-magic realism: raids must feel plausible, not fantastical | Medium — decide raid policy first (see below) |

## B. World / realism layer
| Mod | Version found | What it gives us | Maps to | Risk |
|---|---|---|---|---|
| Serene Seasons | NeoForge 1.21.1-10.1.0.3 | Seasons, temp shifts, crop seasonality | GDD 5.D (heating/clothing needs), agriculture realism, Era flavor | Medium — citizen AI + seasons interplay; test early |
| Serene Seasons Plus | NeoForge-1.21.1-2.2.4.0 | Sub-season day/night speed, snow logic | Polish on top of SS | Low |

## C. Industry / energy / food (Create ecosystem)
| Mod | Version found | What it gives us | Maps to | Risk |
|---|---|---|---|---|
| Create Crafts & Additions | neoforge-1.21.1-1.4.2 (latest 1.21.1 = 1.5.11 per wiki) | FE electricity bridge: alternators/motors, wires, accumulators | Era 6->7: progression doc says Era 7 = "FE grid". C&A is our canon FE source | Medium — wire heat/limits addon exists too ("Advanced Electricity"); check interplay |
| Create: Central Kitchen | 2.1.3 for Create 1.21.1-6.0.4 | Food processing automation | GDD 5.D food supply chain, colony food industry | Low |
| Create: Steam 'n' Rails (Neoforge port) | 0.2.1+neoforge-mc1.21.1 (unofficial port, 2.9M DL) | Classic Create train content: tracks, signals, couplings | Era 3 Rail Age; may COMPLEMENT Loconautics (tracks/signals) or CONFLICT (two train systems) | HIGH — must test SNR + Loconautics + Sable together before adopting. If conflict: choose Loconautics as canonical train physics |

## D. Deliberately NOT pursuing (for now)
- Talking Colonists (Gemini API AI chat) — out of scope, network dependency, realism break
- Spell Colonies / High Magic styles — zero-magic pillar violation
- Any teleportation mod — violates "no wireless teleportation" pillar

## Open questions (feed into 04_DECISION_LOG when decided)
1. Raid policy: keep MineColonies raids (bandits = plausible) but strip fantasy mobs? The Hordes Addon may not be enough.
2. Train canon: Loconautics-only, or SNR tracks/signals + Loconautics physics? (test matrix needed)
3. Nutrition: adopt Spice of MC Life Carrot, or build our own food-group model in Spec D? (we probably want our own — Carrot only touches hearts)
4. Logistics glue: SupplyLines vs Create: Colony Logistics vs MineColoniesXCreateMod vs homegrown KubeJS hooks?
5. Is Serene Seasons compatible with MineColonies farming jobs + our background sim (Spec E)? Test before commit.
