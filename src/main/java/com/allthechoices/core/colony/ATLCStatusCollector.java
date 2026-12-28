package com.allthechoices.core.colony;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;

import com.allthechoices.core.bridge.ATLCHousingHappinessModifier;
import com.allthechoices.core.quality.ATLCCitizenStats;
import com.allthechoices.core.status.ATLCColonyStatus;
import com.allthechoices.core.status.ATLCNationStatus;
import com.allthechoices.core.status.ATLCStatusStore;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.ICitizenData;
import com.mojang.logging.LogUtils;

/**
 * Walks colonies + citizens, feeds their stats into the ledger, and recomputes colony /
 * nation status (Phase 2A, docs/07_PHASE_SPECS/phase2_status_and_skills.md §2A item 6).
 *
 * <p><b>Event-driven, never per-tick (perf budget §7).</b> Recompute fires only when the
 * caller marks something dirty ({@link #markColonyDirty}) and then calls {@link #flush}.
 * A flush with nothing dirty does ZERO recomputes — the lab counts them to prove it.
 * Writes are batched: one {@code persist()} per flush, not per citizen.
 *
 * <p>MC-touching: only class-loaded inside the {@code hasMineColonies()} guard, so the mod
 * boots without MineColonies. API packages runtime-verified against the 1.21.1 jar
 * (DEC-039/DEC-042): {@code IColony.getID()/getCitizenManager()},
 * {@code ICitizenManager.getCitizens()}, {@code ICitizenData.getId()/getCitizenHappinessHandler()},
 * family links {@code isRelatedTo/doesLiveWith}.
 */
public final class ATLCStatusCollector {

    private static final Logger LOGGER = LogUtils.getLogger();

    private final ATLCStatusSavedData savedData;
    private final List<Integer> dirtyColonies = new ArrayList<>();
    private int recomputeCount;

    public ATLCStatusCollector(final ATLCStatusSavedData savedData) {
        this.savedData = savedData;
    }

    public ATLCStatusStore store() {
        return savedData.store();
    }

    public ATLCStatusSavedData savedData() {
        return savedData;
    }

    // ---- event-driven dirty tracking + recompute counting (kill criterion 4) ----

    public void markColonyDirty(final int colonyId) {
        if (!dirtyColonies.contains(colonyId)) {
            dirtyColonies.add(colonyId);
        }
    }

    public int recomputeCount() {
        return recomputeCount;
    }

    public void resetRecomputeCount() {
        recomputeCount = 0;
    }

    /**
     * Recompute each dirty colony once, then the nation — and only if something was dirty.
     * Bounded work per flush; zero recomputes when nothing changed.
     */
    public void flush(final List<IColony> colonies, final Map<Integer, Double> buildingQualityByColony) {
        if (dirtyColonies.isEmpty()) {
            return; // nothing changed -> zero recomputes (perf budget §7)
        }
        for (final Integer id : new ArrayList<>(dirtyColonies)) {
            for (final IColony colony : colonies) {
                if (colony.getID() == id) {
                    recomputeColony(colony, buildingQualityByColony.getOrDefault(id, 0.0));
                    break;
                }
            }
        }
        dirtyColonies.clear();
        recomputeNation();
        savedData.persist(); // batched dirty-flag write — once per flush
    }

    /**
     * Recompute one colony's status from its members' ledger stats. {@code buildingQuality}
     * comes from registered ATLC compositions (Phase 2: lab-registered; real
     * placed-building mapping deepens Phase 3).
     */
    public void recomputeColony(final IColony colony, final double buildingQuality) {
        recomputeCount++;
        final int colonyId = colony.getID();
        final List<ICitizenData> citizens = colony.getCitizenManager().getCitizens();
        final List<ATLCCitizenStats> members = new ArrayList<>();
        for (final ICitizenData citizen : citizens) {
            final ATLCCitizenStats stats = store().getCitizenStats(colonyId, citizen.getId());
            if (stats != null) {
                members.add(stats);
            }
        }
        final int households = countHouseholds(citizens);
        final ATLCColonyStatus status = ATLCColonyStatus.aggregate(members, households, buildingQuality);
        store().setColonyStatus(colonyId, status);
        LOGGER.debug("[ATLC Status] recomputed colony {} ({}): {}", colonyId, colony.getName(), status.describe());
    }

    /** Recompute the nation from all colony statuses in the ledger (population-weighted). */
    public void recomputeNation() {
        recomputeCount++;
        final ATLCNationStatus nation = ATLCNationStatus.aggregate(store().colonyStatuses());
        store().setNationStatus(nation);
        LOGGER.debug("[ATLC Status] recomputed nation: {}", nation.describe());
    }

    /**
     * Household count via union-find over the engine's family links (free — DEC/Q2).
     * Citizens with no family links (e.g. data-only lab citizens) are each their own
     * household. O(n²) pairwise over a colony's citizens; fine at colony scale, and it
     * only runs on a dirty flush, never per tick.
     */
    static int countHouseholds(final List<ICitizenData> citizens) {
        final int n = citizens.size();
        final int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                final ICitizenData a = citizens.get(i);
                final ICitizenData b = citizens.get(j);
                if (a.isRelatedTo(b) || a.doesLiveWith(b)) {
                    union(parent, i, j);
                }
            }
        }
        int roots = 0;
        for (int i = 0; i < n; i++) {
            if (find(parent, i) == i) {
                roots++;
            }
        }
        return roots;
    }

    private static int find(final int[] parent, final int start) {
        int root = start;
        while (parent[root] != root) {
            root = parent[root];
        }
        int cur = start; // path compression (no reassignment of the parameter)
        while (parent[cur] != root) {
            final int next = parent[cur];
            parent[cur] = root;
            cur = next;
        }
        return root;
    }

    private static void union(final int[] parent, final int a, final int b) {
        final int ra = find(parent, a);
        final int rb = find(parent, b);
        if (ra != rb) {
            parent[ra] = rb;
        }
    }

    /**
     * Re-attach the housing happiness modifier from persistent ledger stats (DEC-039
     * carry-over / kill criterion 3). The engine drops our modifier on its own load, so on
     * server start we walk the colony and rebuild one modifier per citizen that has stats.
     * Idempotent: skips citizens that already carry the modifier.
     *
     * @return number of modifiers re-attached
     */
    public int reAttachHappinessModifiers(final IColony colony) {
        final int colonyId = colony.getID();
        int attached = 0;
        for (final ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            final ATLCCitizenStats stats = store().getCitizenStats(colonyId, citizen.getId());
            if (stats == null) {
                continue;
            }
            if (citizen.getCitizenHappinessHandler().getModifiers().contains(ATLCHousingHappinessModifier.ID)) {
                continue; // already attached — don't double up
            }
            citizen.getCitizenHappinessHandler().addModifier(new ATLCHousingHappinessModifier(stats));
            attached++;
        }
        return attached;
    }
}