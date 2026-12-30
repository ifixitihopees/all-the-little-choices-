# 🤖 AI AGENT INSTRUCTIONS - READ THIS FIRST

**You are resuming work on the "All the Little Choices" Minecraft modpack project.**

## MANDATORY RESUME PROTOCOL (Follow exactly)

### Step 1: Read Current State
Read `docs/05_TASK_TRACKER.md` and find the **"CURRENT FOCUS"** section at the top.

### Step 2: State Back to User
Say this EXACT format to the user:
```
Current focus: [Phase/stage from CURRENT FOCUS]
Last completed: [What was finished last session]
Next task: [Specific immediate task]
Shall I proceed?
```

### Step 3: Wait for Confirmation
**DO NOT BUILD ANYTHING** until user says "yes", "go ahead", "proceed", or similar.

If CURRENT FOCUS is missing, unclear, or you're unsure → **ASK USER**, do not guess.

---

## During Work

### Automatic Checkpoints (CRITICAL for recovery)
**Update progress EVERY TIME you complete a significant milestone:**

After completing each of these, IMMEDIATELY update `docs/05_TASK_TRACKER.md` CURRENT FOCUS section:
- ✅ Built a new class/file
- ✅ Fixed a bug (with root cause)
- ✅ Passed a lab test / kill criterion
- ✅ Made a decision (log DEC-XXX first)
- ✅ Discovered something important (add to COMMON_GOTCHAS.md if it's a gotcha)

**Format for mid-session updates:**
```
## CURRENT FOCUS (2026-12-30, UPDATED 14:35)
**Phase 3D Stage 3: Batch-Quality Ledger (D2-i)**
- [x] Created ATLCWallLedger class
- [x] Added per-layer integrity tracking
- [ ] Wire batch quality from Architect's Table ← YOU ARE HERE
- [ ] Test master vs apprentice divergence

**Last completed:** Per-layer integrity tracking implemented
**Next immediate task:** Wire batch quality into wall assembly ledger
```

This way, if you get lost or interrupted, the next session can pick up EXACTLY where you left off.
## During Work

### 🔄 AUTOMATIC CHECKPOINTS (CRITICAL for mid-session recovery)
**Update CURRENT FOCUS in 05_TASK_TRACKER.md EVERY TIME you:**
- ✅ Complete a significant milestone (built class, fixed bug, passed test)
- ✅ Make progress on a checklist item
- ✅ Discover something important (gotcha, decision, blocker)
- ✅ Change direction based on new information
- ✅ Start working on a new sub-task within the current focus

**When EXACTLY to update:**
- After reading a spec file and understanding what needs to be done
- After creating/editing any Java/Python file
- After running a lab test (pass OR fail)
- After finding a bug root cause
- After making a decision (log DEC-XXX first, then update focus)
- Before asking user for help (so they see current state)
- Every 15-20 minutes of active work (rule of thumb)

**How to update:**
1. Edit `docs/05_TASK_TRACKER.md`
2. Update the "Currently working on:" line with exact current task
3. Check off completed items in the progress checklist: change `[ ]` to `[x]`
4. Update timestamp: `(2026-12-30, UPDATED 14:35)`
5. Add notes if needed about what you learned or changed

**Example update:**
```
## CURRENT FOCUS (2026-12-30, UPDATED 14:42)
**Phase 3D Stage 3: Batch-Quality Ledger (D2-i)**

### Progress Checklist
- [x] Read Phase 3D spec Stage 3 section ← DONE at 14:38
- [x] Review existing batch quality code ← DONE at 14:40, found ATLCBatchQuality.java
- [ ] Design wall ledger data structure with per-layer integrity ← YOU ARE HERE
...

**Currently working on:** Designing ATLCWallLedger data structure
**Next immediate task:** Create ATLCWallLedger.java with per-layer integrity fields
```

**Why this matters:** If you get lost, interrupted, or the chat crashes, the next session can recover EXACTLY where you left off by reading the CURRENT FOCUS section. No guessing, no re-reading everything from scratch.

### When You Hit a Bug
1. **Check `docs/COMMON_GOTCHAS.md` FIRST** before deep investigation
2. If you find the issue there → use the documented solution
3. If you discover a NEW pitfall → add it to COMMON_GOTCHAS.md immediately
4. **Update CURRENT FOCUS** with what you're debugging and any findings

### When Making Decisions
- New decision? → Log in `docs/04_DECISION_LOG.md` same day (DEC-XXX format)
- New incompatibility? → Update `docs/02_MOD_LIST.md` + `docs/07_RISK_REGISTER.md`
- **Update CURRENT FOCUS** to reflect the decision and its impact on next steps
- **Update CURRENT FOCUS** to reflect the decision impact

---

## At the END of Every Session

### Step 1: Update Current State
Update `docs/00_MASTER_INDEX.md` → "CURRENT STATE" section with timestamp + what completed.

### Step 2: Add Session Log
Add entry to `docs/05_TASK_TRACKER.md` using format from `docs/SESSION_LOG_TEMPLATE.md`:
- What was built/tested/fixed (with specific file names)
- Runtime proof details (if applicable)
- Decisions made (with DEC-XXX references)
- What's next (specific immediate task + blockers)

### Step 3: Update CURRENT FOCUS
Update the "CURRENT FOCUS" section at top of `docs/05_TASK_TRACKER.md` for the NEXT session.

### Step 4: Commit + Push
```bash
git add .
git commit -m "[PHASE X.Y] Brief description"
git push
```
Verify CI goes green before ending session (if code changed).

---

## Quick Reference Commands

```bash
# Build the mod
JAVA_HOME=~/.local/opt/amazon-corretto-21.0.13.1.2-linux-x64 ./gradlew build

# Run headless server (for testing)
JAVA_HOME=~/.local/opt/amazon-corretto-21.0.13.1.2-linux-x64 ./gradlew runServer

# Fresh world test
rm -rf runs/server/world/
```

---

## Key Files to Know

- **Current work:** Check `docs/05_TASK_TRACKER.md` → CURRENT FOCUS section
- **Phase specs:** All in `docs/07_PHASE_SPECS/` (current: `phase3d_layered_wall_assembly.md`)
- **Common issues:** `docs/COMMON_GOTCHAS.md` (check before debugging!)
- **Decision log:** `docs/04_DECISION_LOG.md` (log new decisions here)
- **Session template:** `docs/SESSION_LOG_TEMPLATE.md` (use for end-of-session logs)

---

## Execution Model

**Your role:** Write ALL Java code, Python tools, and documentation.  
**User's role:** Direct strategy, review in plain language, make design decisions.

Work in small increments: one spec at a time, kill criteria per phase.

---

## Red Flags - STOP and Ask User If:

- ❌ CURRENT FOCUS section is missing or unclear
- ❌ You're about to make a major architectural decision without user input
- ❌ A lab test fails and you don't understand why (check COMMON_GOTCHAS.md first!)
- ❌ You need to change a locked decision (DEC-XXX)
- ❌ CI is red after your push

---

**Remember:** The goal is to make this project as easy as possible to pick up and continue. Follow the protocol, document everything, and always check COMMON_GOTCHAS.md before debugging!
