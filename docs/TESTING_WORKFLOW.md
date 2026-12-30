# Testing the New Workflow

## How to Test Resume Protocol in a New Chat

### Step 1: Start a completely new chat session
Close this chat or open a new one.

### Step 2: Use the EXACT required prompt
Copy and paste this exact text:

```
Continue the All the Little Choices project. Read 00_MASTER_INDEX.md, then check the CURRENT FOCUS section in 05_TASK_TRACKER.md, and tell me what you'll work on next.
```

### Step 3: Verify the AI agent follows the protocol correctly

The AI agent should:

✅ **Read `AI_AGENT_INSTRUCTIONS.md`** (if it exists in project root)  
✅ **Read `docs/00_MASTER_INDEX.md`** — check Current Phase Status Quick Reference  
✅ **Read `docs/05_TASK_TRACKER.md`** — find CURRENT FOCUS section at top  

✅ **State back to you EXACTLY like this:**
```
Current focus: [Phase/stage from CURRENT FOCUS]
Last completed: [What was finished last session]
Next task: [Specific immediate task]
Shall I proceed?
```

✅ **Wait for your confirmation** before building anything  
❌ **NOT guess** if CURRENT FOCUS is missing or unclear — should ASK you instead

---

## What Should Happen

### If Everything Works Correctly:

1. Agent reads all required files
2. Agent states back the current focus clearly
3. Agent waits for your "yes" before proceeding
4. You can then say "yes, proceed" or give different direction

### If Something Is Wrong:

If the agent:
- ❌ Starts building without asking → Protocol not enforced
- ❌ Guesses what to do instead of asking → CURRENT FOCUS unclear
- ❌ Doesn't mention checking COMMON_GOTCHAS.md → Instructions not read
- ❌ Jumps straight into code → Resume protocol skipped

→ **Report back** and we'll fix the enforcement!

---

## Expected Output Example

When you use the required prompt, you should see something like:

```
I've read the project files. Here's the current state:

Current focus: Phase 3D Stage 3: Batch-Quality Ledger (D2-i)
Last completed: Stage 2 physical layered blueprint + material-aware rendering (DEC-056)
Next task: Build Stage 3 batch-quality ledger with per-layer integrity tracking

Shall I proceed?
```

Then wait for your response before doing anything else.

---

## Validation Script

You can also run the validation script to check that all files are properly structured:

```bash
bash validate_workflow.sh
```

This checks:
- ✅ All required files exist
- ✅ Required sections are present
- ✅ Warnings and instructions are in place

---

## Troubleshooting

### "The agent didn't follow the protocol"

**Possible causes:**
1. Agent didn't read `AI_AGENT_INSTRUCTIONS.md` → Check it exists in project root
2. Agent skipped CURRENT FOCUS section → Check it's at top of 05_TASK_TRACKER.md
3. Agent started coding immediately → Enforcement rules not clear enough

**Fix:** Add more explicit warnings or move instructions to even more prominent locations.

### "CURRENT FOCUS section is missing"

**Fix:** The section should be at the very top of `docs/05_TASK_TRACKER.md` after the warning banner. If it's missing, add it back using the template from this session.

### "Agent doesn't know about COMMON_GOTCHAS.md"

**Fix:** Make sure the reference is in both:
- `AI_AGENT_INSTRUCTIONS.md` (during work section)
- `docs/00_MASTER_INDEX.md` (troubleshooting quick reference)

---

## Success Criteria

The workflow is working correctly when:

1. ✅ New chat uses the required prompt
2. ✅ Agent reads all required files automatically
3. ✅ Agent states back current focus clearly
4. ✅ Agent waits for confirmation before building
5. ✅ Agent checks COMMON_GOTCHAS.md when debugging
6. ✅ Agent updates documentation at end of session

---

**Created:** 2026-12-30  
**Purpose:** Test that workflow improvements actually work in practice
