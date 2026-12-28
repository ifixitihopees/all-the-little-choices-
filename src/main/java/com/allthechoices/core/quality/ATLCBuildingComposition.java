package com.allthechoices.core.quality;

import java.util.ArrayList;
import java.util.List;

/**
 * A building as an aggregation of rooms (doc 16 §4: "a building is not an object —
 * it's an aggregation"). Rooms -> cached quality index with the DEC-027 bottleneck
 * rule. Phase 2 (colony/nation status) aggregates THESE indices — same object,
 * no new model.
 *
 * <p>Perf rule (doc 16 §7): quality is event-driven, never per-tick. The cache is
 * invalidated only when rooms are added/removed/changed.
 */
public final class ATLCBuildingComposition {

    private final String name;
    private final List<ATLCRoomInstance> rooms = new ArrayList<>();
    private double heatSourceW;

    private Double cachedQuality;

    public ATLCBuildingComposition(String name, double heatSourceW) {
        this.name = name;
        this.heatSourceW = heatSourceW;
    }

    public String name() {
        return name;
    }

    public List<ATLCRoomInstance> rooms() {
        return List.copyOf(rooms);
    }

    public int roomCount() {
        return rooms.size();
    }

    public double heatSourceW() {
        return heatSourceW;
    }

    public ATLCBuildingComposition addRoom(ATLCRoomInstance room) {
        if (room == null) {
            throw new IllegalArgumentException("room must not be null");
        }
        rooms.add(room);
        cachedQuality = null;
        return this;
    }

    public ATLCBuildingComposition withHeatSource(double watts) {
        this.heatSourceW = watts;
        cachedQuality = null;
        return this;
    }

    /** Building quality index 0-100 (weighted average + bottleneck penalty). Cached. */
    public double qualityIndex(ATLCCatalogs catalogs) {
        if (cachedQuality == null) {
            if (rooms.isEmpty()) {
                throw new IllegalStateException("composition '" + name + "' has no rooms");
            }
            double[] qualities = rooms.stream().mapToDouble(r -> r.quality(catalogs)).toArray();
            cachedQuality = ATLCQualityMath.buildingQuality(qualities);
        }
        return cachedQuality;
    }

    /** Worst room quality — the bottleneck input (DEC-027). */
    public double worstRoomQuality(ATLCCatalogs catalogs) {
        double min = Double.MAX_VALUE;
        for (ATLCRoomInstance r : rooms) {
            min = Math.min(min, r.quality(catalogs));
        }
        return min;
    }

    /** Heat deficit (watts short) for a given room, using its share of the heat source. */
    public double heatDeficitFor(ATLCRoomInstance room) {
        return ATLCQualityMath.heatDeficitW(room.type().heatDemandW(), heatSourceW, rooms.size());
    }

    @Override
    public String toString() {
        return name + " [quality=" + String.format("%.1f", cachedQuality == null ? -1 : cachedQuality)
                + ", rooms=" + rooms.size() + "]";
    }
}