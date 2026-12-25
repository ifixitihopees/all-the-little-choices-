# Decision Log
Format: DEC-### | date | decision | rationale | alternatives rejected

- DEC-001 | 2026-12 | Target MC 1.21.1 NeoForge | Latest Create ecosystem, Java 21 | none
- DEC-002 | 2026-12 | Zero-magic realism setting | Differentiation from GTNH; fits physics layer | fantasy progression
- DEC-003 | 2026-12 | Parametric stats instead of voltage tiers | Continuous capability curve per pillars | EU/voltage tiers
- DEC-004 | 2026-12 | MineColonies + custom addon (not rewriting MC) | Reuse existing citizen/building systems | full custom NPC mod
- DEC-005 | 2026-12 | Background sim via snapshot/command queue | Needed for mega-city scale | all-chunk simulation
- DEC-006 | 2026-12-25 | Include Create Simulated explicitly (bundled w/ Aeronautics; hard dep of Loconautics) | Loconautics requires Create 6.0 + Sable 2.0 + Simulated 1.3 | hoping Aeronautics bundle covers it (verify in dev env)
- DEC-008 | 2026-12-25 | Monorepo `all-the-little-choices` with docs/ bible inside; single Gradle project (atlc_core) until addon #2 exists, then split modules | Simplest path to first green build; module split is a clean refactor later | separate repos per addon; multi-module day one
- DEC-009 | 2026-12-25 | Dev base = official NeoForge MDK archive/1.21 (Neo 21.1.176, Gradle 8.14.2, Parchment) | Official, minimal, MIT template | ModDevGradle template; hand-rolled build
- DEC-010 | 2026-12-25 | CONFIRMED by user: our addon code = MIT | matches Create/Aeronautics/Loconautics code licenses; friendly | ARR default (MDK default)
- DEC-007 | 2026-12-25 | Rail layer = Create: Loconautics (trains as Sable sub-levels) | Verified rider/dock/schedule APIs in source (Spec G); matches physics-first vision | plain Create trains (no physics bodies)

DEC-011 | 2026-12-25 | Repo = github.com/ifixitihopees/all-the-little-choices- (public, user-created). Push method = control panel + locally-stored fine-grained PAT (studio GitHub integration is read-only). Wrapper jar stays out of git; auto-downloaded.
