package com.allthechoices.core.building;

import com.allthechoices.core.ATLCCore;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import com.minecolonies.core.colony.jobs.views.DefaultJobView;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Custom JobEntry registrations on MineColonies' public JOBS registry key
 * (CommonMinecoloniesAPIImpl.JOBS — a NeoForge NewRegistryEvent registry,
 * bytecode-verified 2026-12-27, same pattern as the proven BUILDINGS one) under
 * our own namespace. Phase 3B Stage 1 (DEC-045 D2 Option B): the api-clean
 * crafter's job — our own {@link ATLCArchitectsTableJob}, not a native core job.
 * ONLY class-load this from ATLCMineColoniesIntegration (MineColonies-present guard).
 */
public final class ATLCJobs {

    public static final DeferredRegister<JobEntry> JOBS =
            DeferredRegister.create(CommonMinecoloniesAPIImpl.JOBS, ATLCCore.MODID);

    /** The Architect's Table crafter job (docs/07_PHASE_SPECS/phase3b_architects_table.md §Stage 1). */
    public static final DeferredHolder<JobEntry, JobEntry> ARCHITECTS_TABLE =
            JOBS.register("atlc_architects_table", () -> new JobEntry.Builder()
                    .setJobProducer(ATLCArchitectsTableJob::new)
                    // createJobEntry() requireNonNull's the view producer (crash-verified
                    // 2026-12-27); DefaultJobView is the same core-view pattern the proven
                    // BuildingEntries use (DefaultBuildingInstance/EmptyView). Client sync
                    // is Stage 2 — headless never builds views.
                    .setJobViewProducer(() -> DefaultJobView::new)
                    .setRegistryName(ResourceLocation.fromNamespaceAndPath(ATLCCore.MODID, "atlc_architects_table"))
                    .createJobEntry());

    private ATLCJobs() {
    }
}