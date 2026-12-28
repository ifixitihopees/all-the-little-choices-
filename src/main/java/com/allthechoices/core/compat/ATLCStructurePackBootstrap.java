package com.allthechoices.core.compat;

import org.slf4j.Logger;

import com.ldtteam.structurize.storage.ServerStructurePackLoader;
import com.mojang.logging.LogUtils;

/**
 * Single-player structure-pack bootstrap (root-caused via jstack thread dump, Dec 2026).
 *
 * Structurize only kicks off its SERVER-side structure-pack loading from
 * FMLDedicatedServerSetupEvent (LifecycleSubscriber#onDedicatedServerInit) — an event
 * that never fires on an integrated (single-player) server. There,
 * ServerStructurePackLoader.loadingState stays UNINITIALIZED and StructurePacks'
 * "packs finished loading" barrier never opens, so the blocking
 * StructurePacks.getBlueprint(...) waits forever ON THE SERVER THREAD — the world-load
 * screen sticks at 100% (observed in the dev client with the Architect's Table lab;
 * dedicated servers never hit it because the event fires there).
 *
 * Fix: when a lab is about to make a blocking blueprint read, fire the engine's own
 * loader if the state is still UNINITIALIZED. Verified from bytecode that
 * onServerStarting() only sets the state and dispatches filesystem discovery to the
 * Structurize IO pool — the load task touches no server-thread state, so the brief
 * wait inside getBlueprint resolves in seconds instead of deadlocking. Idempotent:
 * a no-op once the engine (dedicated server) or a previous call started the load.
 *
 * DEC-013: references Structurize classes directly — only call from lab code that is
 * itself class-loaded inside a mod-presence guard (all blueprint-reading labs are;
 * MineColonies hard-depends on Structurize).
 */
public final class ATLCStructurePackBootstrap {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[ATLC StructurePacks] ";

    private ATLCStructurePackBootstrap() {
    }

    /**
     * Ensure server-side structure packs are loading (or already loaded) before a
     * blocking StructurePacks.getBlueprint / getStructurePack call. Call from the
     * lab code path, never from an unguarded context.
     */
    public static void ensureServerPackLoading() {
        if (ServerStructurePackLoader.loadingState
                == ServerStructurePackLoader.ServerLoadingState.UNINITIALIZED) {
            ServerStructurePackLoader.onServerStarting();
            LOGGER.info(TAG + "loadingState was UNINITIALIZED — integrated servers never "
                    + "auto-trigger pack loading (the engine only does it on dedicated "
                    + "servers), so we fired the engine loader; the first blueprint read "
                    + "will briefly wait for the IO task to finish.");
        }
    }
}