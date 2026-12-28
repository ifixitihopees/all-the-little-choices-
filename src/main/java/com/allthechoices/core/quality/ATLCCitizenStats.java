package com.allthechoices.core.quality;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * A citizen's stat block (doc 16 §5, Q1 confirmed: small core set, many inputs).
 *
 * <p>Stats are plain numbers so they're legible (educational pillar) and cheap to
 * tick (perf budget §7 — this is the Tier-1 ghost-citizen data shape; 10k of these
 * must stay under half a millisecond per tick, Spike B basis).
 *
 * <p>NBT save/load is explicit (no reflection — greppable, per the spec's
 * extensibility checklist). Adding a stat = add a field + one line in write/read +
 * one line here. The lab's round-trip check covers it automatically.
 *
 * <p>Skills are a data-driven map (id -> xp): bricklaying/woodwork ship in the
 * catalog era; new skills are new ids, no code (extensibility rule 1).
 */
public final class ATLCCitizenStats {

    public static final String NBT_ROOT = "atlcStats";
    public static final String NBT_MORALE = "morale";
    public static final String NBT_HOUSING = "housingSat";
    public static final String NBT_HEALTH = "health";
    public static final String NBT_FATIGUE = "fatigue";
    public static final String NBT_JOB_XP = "jobXp";
    public static final String NBT_SKILLS = "skills";
    public static final String NBT_EDUCATION = "education";
    public static final String NBT_SKILL_ID = "id";
    public static final String NBT_SKILL_XP = "xp";

    /** Skill ids registered as data today; more arrive with Phase 2 builder tracks. */
    public static final String SKILL_BRICKLAYING = "atlc:bricklaying";
    public static final String SKILL_WOODWORK = "atlc:woodwork";

    private double morale = 50;
    private double housingSatisfaction = 50;
    private double health = 85;
    private double fatigue = 20;
    private double jobXp = 0;
    private int educationLevel = 0;
    private final Map<String, Double> skillXp = new LinkedHashMap<>();

    public ATLCCitizenStats() {
    }

    /** Copy constructor — the lab uses this for "identical citizens, different housing". */
    public ATLCCitizenStats(ATLCCitizenStats other) {
        this.morale = other.morale;
        this.housingSatisfaction = other.housingSatisfaction;
        this.health = other.health;
        this.fatigue = other.fatigue;
        this.jobXp = other.jobXp;
        this.educationLevel = other.educationLevel;
        this.skillXp.putAll(other.skillXp);
    }

    public double morale() {
        return morale;
    }

    public void setMorale(double v) {
        this.morale = ATLCQualityMath.clamp100(v);
    }

    public double housingSatisfaction() {
        return housingSatisfaction;
    }

    public void setHousingSatisfaction(double v) {
        this.housingSatisfaction = ATLCQualityMath.clamp100(v);
    }

    public double health() {
        return health;
    }

    public void setHealth(double v) {
        this.health = ATLCQualityMath.clamp100(v);
    }

    public double fatigue() {
        return fatigue;
    }

    public void setFatigue(double v) {
        this.fatigue = ATLCQualityMath.clamp100(v);
    }

    public double jobXp() {
        return jobXp;
    }

    public void addJobXp(double xp) {
        this.jobXp += xp;
    }

    public int educationLevel() {
        return educationLevel;
    }

    public void setEducationLevel(int level) {
        this.educationLevel = Math.max(0, level);
    }

    public Map<String, Double> skillXp() {
        return Map.copyOf(skillXp);
    }

    public double skillXp(String skillId) {
        return skillXp.getOrDefault(skillId, 0.0);
    }

    public void addSkillXp(String skillId, double xp) {
        skillXp.merge(skillId, xp, Double::sum);
    }

    /** Skill level 0+ from xp: level = floor(sqrt(xp / 50)). Tunable in one place. */
    public static int skillLevel(double xp) {
        return (int) Math.floor(Math.sqrt(Math.max(0, xp) / 50.0));
    }

    /** Phase 2/4 hook (generational stats, Q1): schooling raises educationLevel,
     * which will shape what children inherit. Logged in Phase 1, wired later. */
    public String describe() {
        return String.format("morale=%.1f housing=%.1f health=%.1f fatigue=%.1f jobXp=%.0f edu=%d skills=%s",
                morale, housingSatisfaction, health, fatigue, jobXp, educationLevel,
                skillXp.entrySet().stream()
                        .map(e -> e.getKey() + ":L" + skillLevel(e.getValue()))
                        .reduce((a, b) -> a + ", " + b).orElse("-"));
    }

    // ---- persistence (kill criterion 2 / DEC-021a: stats survive save/load) ----

    public void writeToNBT(CompoundTag tag) {
        CompoundTag root = new CompoundTag();
        root.putDouble(NBT_MORALE, morale);
        root.putDouble(NBT_HOUSING, housingSatisfaction);
        root.putDouble(NBT_HEALTH, health);
        root.putDouble(NBT_FATIGUE, fatigue);
        root.putDouble(NBT_JOB_XP, jobXp);
        root.putInt(NBT_EDUCATION, educationLevel);
        ListTag skills = new ListTag();
        for (Map.Entry<String, Double> e : skillXp.entrySet()) {
            CompoundTag s = new CompoundTag();
            s.putString(NBT_SKILL_ID, e.getKey());
            s.putDouble(NBT_SKILL_XP, e.getValue());
            skills.add(s);
        }
        root.put(NBT_SKILLS, skills);
        tag.put(NBT_ROOT, root);
    }

    public static ATLCCitizenStats readFromNBT(CompoundTag tag) {
        ATLCCitizenStats stats = new ATLCCitizenStats();
        if (!tag.contains(NBT_ROOT, Tag.TAG_COMPOUND)) {
            return stats;
        }
        CompoundTag root = tag.getCompound(NBT_ROOT);
        stats.morale = ATLCQualityMath.clamp100(root.getDouble(NBT_MORALE));
        stats.housingSatisfaction = ATLCQualityMath.clamp100(root.getDouble(NBT_HOUSING));
        stats.health = ATLCQualityMath.clamp100(root.getDouble(NBT_HEALTH));
        stats.fatigue = ATLCQualityMath.clamp100(root.getDouble(NBT_FATIGUE));
        stats.jobXp = root.getDouble(NBT_JOB_XP);
        stats.educationLevel = Math.max(0, root.getInt(NBT_EDUCATION));
        ListTag skills = root.getList(NBT_SKILLS, Tag.TAG_COMPOUND);
        for (int i = 0; i < skills.size(); i++) {
            CompoundTag s = skills.getCompound(i);
            stats.skillXp.put(s.getString(NBT_SKILL_ID), s.getDouble(NBT_SKILL_XP));
        }
        return stats;
    }
}