#!/bin/bash
# Validate that all workflow improvement files exist and have required sections

echo "=== Validating Workflow Improvements ==="
echo ""

# Check 1: Master Index has required sections
echo "✓ Checking 00_MASTER_INDEX.md..."
if grep -q "⚠️ AI AGENT: READ \`AI_AGENT_INSTRUCTIONS.md\`" docs/00_MASTER_INDEX.md; then
    echo "  ✅ Has AI agent warning at top"
else
    echo "  ❌ MISSING: AI agent warning at top"
    exit 1
fi

if grep -q "## CURRENT STATE" docs/00_MASTER_INDEX.md; then
    echo "  ✅ Has CURRENT STATE section"
else
    echo "  ❌ MISSING: CURRENT STATE section"
    exit 1
fi

if grep -q "## How to resume in ANY new chat" docs/00_MASTER_INDEX.md; then
    echo "  ✅ Has resume instructions"
else
    echo "  ❌ MISSING: Resume instructions"
    exit 1
fi

if grep -q "## MANDATORY WORKFLOW RULES" docs/00_MASTER_INDEX.md; then
    echo "  ✅ Has mandatory workflow rules"
else
    echo "  ❌ MISSING: Mandatory workflow rules"
    exit 1
fi

# Check 2: Task Tracker has CURRENT FOCUS section
echo ""
echo "✓ Checking 05_TASK_TRACKER.md..."
if grep -q "## ⚠️ AI AGENTS: READ THIS FIRST ⚠️" docs/05_TASK_TRACKER.md; then
    echo "  ✅ Has AI agent warning at top"
else
    echo "  ❌ MISSING: AI agent warning at top"
    exit 1
fi

if grep -q "## CURRENT FOCUS" docs/05_TASK_TRACKER.md; then
    echo "  ✅ Has CURRENT FOCUS section"
else
    echo "  ❌ MISSING: CURRENT FOCUS section"
    exit 1
fi

# Check 3: AI_AGENT_INSTRUCTIONS.md exists and has key sections
echo ""
echo "✓ Checking AI_AGENT_INSTRUCTIONS.md..."
if [ -f AI_AGENT_INSTRUCTIONS.md ]; then
    echo "  ✅ File exists"
    
    if grep -q "MANDATORY RESUME PROTOCOL" AI_AGENT_INSTRUCTIONS.md; then
        echo "  ✅ Has resume protocol"
    else
        echo "  ❌ MISSING: Resume protocol"
        exit 1
    fi
    
    if grep -q "At the END of Every Session" AI_AGENT_INSTRUCTIONS.md; then
        echo "  ✅ Has end-of-session instructions"
    else
        echo "  ❌ MISSING: End-of-session instructions"
        exit 1
    fi
else
    echo "  ❌ MISSING: AI_AGENT_INSTRUCTIONS.md file"
    exit 1
fi

# Check 4: COMMON_GOTCHAS.md exists and has categories
echo ""
echo "✓ Checking COMMON_GOTCHAS.md..."
if [ -f docs/COMMON_GOTCHAS.md ]; then
    echo "  ✅ File exists"
    
    if grep -q "## MineColonies / Structurize API" docs/COMMON_GOTCHAS.md; then
        echo "  ✅ Has MineColonies section"
    else
        echo "  ❌ MISSING: MineColonies section"
        exit 1
    fi
    
    if grep -q "## Domum Ornamentum" docs/COMMON_GOTCHAS.md; then
        echo "  ✅ Has Domum Ornamentum section"
    else
        echo "  ❌ MISSING: Domum Ornamentum section"
        exit 1
    fi
else
    echo "  ❌ MISSING: COMMON_GOTCHAS.md file"
    exit 1
fi

# Check 5: SESSION_LOG_TEMPLATE.md exists
echo ""
echo "✓ Checking SESSION_LOG_TEMPLATE.md..."
if [ -f docs/SESSION_LOG_TEMPLATE.md ]; then
    echo "  ✅ File exists"
    
    if grep -q "## Example (from Phase 3D Stage 2):" docs/SESSION_LOG_TEMPLATE.md; then
        echo "  ✅ Has example session log"
    else
        echo "  ❌ MISSING: Example session log"
        exit 1
    fi
else
    echo "  ❌ MISSING: SESSION_LOG_TEMPLATE.md file"
    exit 1
fi

# Check 6: WORKFLOW_IMPROVEMENTS_2026-12-30.md exists
echo ""
echo "✓ Checking WORKFLOW_IMPROVEMENTS_2026-12-30.md..."
if [ -f docs/WORKFLOW_IMPROVEMENTS_2026-12-30.md ]; then
    echo "  ✅ File exists"
else
    echo "  ❌ MISSING: WORKFLOW_IMPROVEMENTS_2026-12-30.md file"
    exit 1
fi

echo ""
echo "=== ✅ ALL VALIDATION CHECKS PASSED ==="
echo ""
echo "Workflow improvements are properly structured and ready to use."
echo ""
echo "Next steps:"
echo "1. Commit these changes: git add . && git commit -m '[DOCS] Add workflow improvements'"
echo "2. Push to GitHub: git push"
echo "3. Test resumption in a new chat using the required prompt"
