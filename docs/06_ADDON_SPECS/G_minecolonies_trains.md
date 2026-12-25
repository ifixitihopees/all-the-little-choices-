# Spec G: MineColonies x Trains Compatibility
Status: RESEARCH DONE (source dive 2026-12-25, repo cloned, 1230 java files read)
Goal: MineColonies citizens use Create trains (via Loconautics/Sable) as transit —
commuting, cargo hauling, colony logistics.

## SOURCE FINDINGS (Create-Loconautics, branch "indev")
Architecture: every train car IS a Sable sub-level (real physics body). Trains can
bump, derail, cross portals, carry other sub-levels.

### 1. Passenger system EXISTS and is entity-generic — key file:
common/sable/SubLevelPassengers.java (302 lines)
- Works on ANY Entity, not just players (mobs included).
- Capture: scans entities within car AABB; tracks via Sable internal API:
  Sable.HELPER.getTrackingSubLevel(entity) and
  EntityMovementExtension.sable$setTrackingSubLevel(sub) (mixin interface).
- Entities inside the car volume get carried automatically (position, velocity,
  rotation preserved; re-seated via Create SeatBlock.sitDown() if on a seat).
- Handles dimension travel + portals (SableTeleportation.java exists).
=> MINECOLONIES CITIZENS (LivingEntity) CAN PHYSICALLY RIDE TRAINS. This is the
   big green light. Citizens sitting on SeatBlocks inside a car get carried.

### 2. Docking system — common/dock/IDockable.java
- Interface: getDockPoint(), getDockOrientation(), canDock(), onDocked/Undocked,
  getDockedFluidHandler() (IFluidHandler), getDockedItemHandler() (IItemHandler).
=> AUTOMATIC CARGO/FLUID TRANSFER at stations. Perfect for colony supply lines
   (GDD 5.B shipping manifests): train docks at colony warehouse, items move
   through the item handler. We may not even need chests-hoppers hacks.

### 3. Stations & schedules
- trainphysics/station/: TrainStations.java (596 lines), StationOccupancy,
  StationLanding, StationChunkTickets.
- content/schedule/: Schedule, ScheduleEntry, ScheduleInstruction,
  ScheduleWaitCondition (wait-until conditions per leg!).
- CC:Tweaked peripheral: compat/computercraft/LoconauticsTrainPeripheral.java +
  CcSchedule.java — schedules are FULLY PROGRAMMABLE FROM LUA
  (entries, instructions, wait conditions, cyclic flag).
=> Trains can run on real timetables; we can even drive them from computers
   (fits our "Early/Late Computers" era progression, GDD 3.F).

### 4. Hard requirements & fragility
- Requires: Create 6.0, Sable 2.0, Create Simulated 1.3.
- README warning: "reaches deep into Create, Sable and Create Simulated with
  mixins. A new version of any of them can break it."
=> PIN versions in the pack. Track upstream releases. (Risk R6 in register.)

## WHAT WE STILL HAVE TO BUILD (the compat addon)
1. MineColonies building: "Train Station" schematic + job logic.
2. Citizen travel goal: AI to pathfind to station, board seat, ride, exit at
   destination station. (MineColonies navigation system integration.)
3. Cargo jobs: citizen loads warehouse -> station dock; train schedule moves it.
4. Fallback: no train/schedule -> citizens use vanilla-style pathing.
5. Optional: station network GUI (lines, timetables) via our addon or CC:Tweaked.

## Open questions (updated)
- [x] Rider API? YES — entity-generic passenger capture/restore in Sable sub-levels.
- [ ] Does Sable tracking survive long rides across many chunks reliably for mobs?
      (Portals yes; test mob riding in dev env.)
- [ ] MineColonies citizen pathfinding INTO a moving sub-level (station platform
      vs car floor height differences).
- [ ] Do we need our own mixin to force-set tracking for citizens, or does
      standing-in-volume suffice? (Source suggests in-volume capture works.)
- [ ] Schedule UI for players without CC:Tweaked (Loconautics has StationGui/ScheduleGui
      client classes — check what they expose).

## Legal note
Loconautics code = MIT (we can freely depend on and even copy code patterns).
Art = ARR (never reuse textures/models/lang). Sable = PolyForm Shield: depending
on it is fine; building a competing physics library would NOT be. See 08_LICENSES.md.
