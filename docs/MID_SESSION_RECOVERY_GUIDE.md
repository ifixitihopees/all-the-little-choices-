# 🔄 MID-SESSION RECOVERY GUIDE

## What If I Get Lost or Interrupted?

This guide explains how to recover your place if you get lost, interrupted, or the chat crashes mid-session.

---

## The Automatic Checkpoint System

### How It Works

The CURRENT FOCUS section in `docs/05_TASK_TRACKER.md` is updated **automatically during work**, not just at session end. This means:

✅ Progress is saved continuously  
✅ You can recover exactly where you left off  
✅ No re-reading everything from scratch  
✅ Clear "currently working on" status always visible  

### When Updates Happen

AI agents are instructed to update CURRENT FOCUS after:
- Reading a spec file and understanding what needs to be done
- Creating/editing any Java/Python file
- Running a lab test (pass OR fail)
- Finding a bug root cause
- Making a decision (log DEC-XXX first, then update focus)
- Before asking user for help
- Every 15-20 minutes of active work (rule of thumb)

---

## How to Recover After an Interruption

### Scenario 1: You Got Lost Mid-Session

**What happened:** You were working on something, got confused about what comes next, or forgot what you just did.

**How to recover:**
1. Read the CURRENT FOCUS section at top of `docs/05_TASK_TRACKER.md`
2. Look at the "Currently working on:" line — this tells you EXACTLY where you were
3. Check the progress checklist — see what's done `[x]` vs pending `[ ]`
4. Continue from the first unchecked item
5. If unclear, ask: "Based on CURRENT FOCUS, what should I do next?"

### Scenario 2: The Chat Crashed or Timed Out

**What happened:** Connection lost, chat closed unexpectedly, or session expired.

**How to recover:**
1. Start a new chat with the required prompt:
   ```
   Continue the All the Little Choices project. Read 00_MASTER_INDEX.md, then check the CURRENT FOCUS section in 05_TASK_TRACKER.md, and tell me what you'll work on next.
   ```
2. Agent will read CURRENT FOCUS and state back where you left off
3. Confirm with "yes, proceed" or give different direction
4. Agent continues from exact point of interruption

### Scenario 3: You Want to Review What Was Done

**What happened:** You want to see progress history or understand what was accomplished.

**How to check:**
1. Look at CURRENT FOCUS checklist in `docs/05_TASK_TRACKER.md` — shows completed items
2. Check session logs in `docs/05_TASK_TRACKER.md` (bottom sections) — detailed history
3. Review git log: `git log --oneline -10` — see recent commits
4. Check COMMON_GOTCHAS.md — see if any new issues were discovered and documented

---

## Example: Recovering Mid-Session

### Before Interruption (CURRENT FOCUS looks like this):

```markdown
## CURRENT FOCUS (2026-12-30, UPDATED 14:42)
**Phase 3D Stage 3: Batch-Quality Ledger (D2-i)**

### Progress Checklist
- [x] Read Phase 3D spec Stage 3 section ← DONE at 14:38
- [x] Review existing batch quality code ← DONE at 14:40, found ATLCBatchQuality.java
- [ ] Design wall ledger data structure with per-layer integrity ← YOU ARE HERE
- [ ] Implement ATLCWallLedger class
- [ ] Wire batch quality from Architect's Table into ledger
- [ ] Test master vs apprentice divergence in room quality

**Last completed:** Reviewed existing batch quality code
**Currently working on:** Designing ATLCWallLedger data structure
**Next immediate task:** Create ATLCWallLedger.java with per-layer integrity fields
```

### After Interruption (New Chat):

**You say:**
```
Continue the All the Little Choices project. Read 00_MASTER_INDEX.md, then check the CURRENT FOCUS section in 05_TASK_TRACKER.md, and tell me what you'll work on next.
```

**Agent responds:**
```
I've read the current state. Here's where we left off:

Current focus: Phase 3D Stage 3: Batch-Quality Ledger (D2-i)
Last completed: Reviewed existing batch quality code (found ATLCBatchQuality.java)
Currently working on: Designing ATLCWallLedger data structure
Next task: Create ATLCWallLedger.java with per-layer integrity fields

Shall I proceed with creating the ATLCWallLedger class?
```

**You say:** "Yes, proceed"

**Agent continues:** Exactly where you left off, no confusion, no re-reading everything.

---

## Why This Works Better Than Old Approach

### ❌ OLD WAY (Session End Only):
- Progress only saved at end of session
- If interrupted mid-session, all context lost
- Next session has to re-read everything to understand state
- Easy to lose track of what was done vs pending
- No clear "you are here" indicator

### ✅ NEW WAY (Continuous Checkpoints):
- Progress saved every 15-20 minutes or after milestones
- Clear "Currently working on:" line shows exact position
- Checklist shows done `[x]` vs pending `[ ]` items
- Timestamp shows when last updated
- Next session picks up EXACTLY where you left off
- No guessing, no re-reading from scratch

---

## Best Practices for Recovery

### 1. Trust the CURRENT FOCUS Section
It's designed to be the single source of truth for "where am I?" Don't second-guess it — if it says you're working on X, that's what you should do next.

### 2. Check the Timestamp
If the timestamp is old (hours/days ago), something may have gone wrong. Ask user: "The last update was [X] hours ago. Should I continue from here or start fresh?"

### 3. Look for Notes
Sometimes there are notes like "← DONE at 14:38" or "found ATLCBatchQuality.java". These provide context about what was learned.

### 4. Verify Before Proceeding
If recovering from an interruption, it's okay to ask: "Based on CURRENT FOCUS, I should create ATLCWallLedger.java. Is that still the right next step?"

### 5. Update Immediately After Recovery
Once you confirm the recovery point, immediately update CURRENT FOCUS with a new timestamp to show you're actively working again.

---

## Troubleshooting Recovery Issues

### "The CURRENT FOCUS section doesn't match what I remember"

**Possible causes:**
1. Agent didn't update during previous session (protocol not followed)
2. You're misremembering what was done
3. Someone else updated it

**Solution:** Trust the written record over memory. If truly uncertain, ask user for clarification.

### "The checklist shows everything as pending but I know I did some work"

**Possible causes:**
1. Agent forgot to check off items (protocol violation)
2. Work was done but not committed/saved properly

**Solution:** Check git log and file modification times to verify what was actually completed. Update checklist to match reality.

### "I don't know which phase/stage I'm on"

**Solution:** Read the CURRENT FOCUS header — it explicitly states the phase and stage. Also check the master index "Current Phase Status Quick Reference" section.

---

## Summary

The automatic checkpoint system means:

✅ **No more lost progress** — Updates happen continuously  
✅ **Easy recovery** — Just read CURRENT FOCUS to know where you are  
✅ **Clear status** — "Currently working on:" line removes ambiguity  
✅ **Timestamp tracking** — Know when last update happened  
✅ **Checklist visibility** — See done vs pending at a glance  

**The key insight:** The CURRENT FOCUS section is your friend. Trust it, update it regularly, and let it guide you back on track after any interruption.

---

**Created:** 2026-12-30  
**Related files:** `AI_AGENT_INSTRUCTIONS.md`, `docs/05_TASK_TRACKER.md`, `docs/SESSION_LOG_TEMPLATE.md`
