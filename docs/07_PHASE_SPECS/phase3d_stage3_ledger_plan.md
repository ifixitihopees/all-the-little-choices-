# PHASE 3D STAGE 3 PLAN — Batch-Quality Ledger (D2-i)

**Goal:** Prove that master-built walls outperform apprentice-built walls in reconstructed room quality, using a persistent ledger to track per-layer batch quality.

## Requirements (from Master Index & Spec v4)
1.  **Kill 3 Proof:** Assemble two identical walls (one master-batch, one apprentice). Reconstructed rooms must show divergence in quality (master > apprentice).
2.  **Persistence:** The ledger must survive save/load (DEC-042 machinery).
3.  **Backward Compatibility:** Walls with no ledger entry behave exactly like Phase 1 (null batch = catalog default).
4.  **Integrity Feed:** Ledger carries per-layer integrity fields for future degradation (Stage 4 hook).

## Implementation Steps

### Step 1: Define the Data Model (`ATLCWallLedgerEntry`)
*   New record/class to hold: `BlockPos`, `List<LayerData>` where `LayerData` = `{materialId, thickness, batchQuality, integrity}`.
*   Pure data, no Minecraft imports (except NBT for persistence).

### Step 2: Extend the Ledger (`ATLCStatusStore`)
*   Add `Map<BlockPos, ATLCWallLedgerEntry> wallLedger`.
*   Update `writeToNBT` / `readFromNBT` to persist this map.
*   Bump schema version (additive-only).

### Step 3: Create the Lab (`ATLCWallLedgerLab`)
*   **Setup:** Fresh world. Build two walls side-by-side using `ATLCCompositeWallSpikeLab` logic but with different batch qualities stamped into their BEs.
*   **Stamping:** When placing the composite wall, write the batch quality to the BE *and* record it in the `ATLCStatusStore`.
*   **Reading:** Use `ATLCWallReaderRegistry` to read the walls back.
*   **Reconstruction:** Convert the read layers into `ATLCRoomInstance.WallLayer`s (using the batch quality from the ledger).
*   **Verification:** Calculate room quality for both rooms. Assert Master > Apprentice.

### Step 4: Verification & Cleanup
*   Run on fresh world.
*   Verify save/load persistence.
*   Update `05_TASK_TRACKER.md` and `00_MASTER_INDEX.md`.

## Estimated Lines of Code
*   `ATLCWallLedgerEntry.java`: ~60 lines
*   `ATLCStatusStore.java` updates: ~40 lines
*   `ATLCWallLedgerLab.java`: ~250 lines (similar complexity to previous labs)
*   **Total:** ~350 lines

## Next Steps after Stage 3
*   Stage 4: Inspector + Insulation Gap.
*   Architect's-Table Segment Item integration.