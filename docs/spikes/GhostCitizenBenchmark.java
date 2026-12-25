
import java.util.*;
import java.io.*;

/**
 * ATLC Spike B: Ghost-citizen cost model (DEC-014 / Spec E v2).
 * Measures: (1) data-only tick cost per citizen count, (2) save serialization
 * cost + bytes/citizen. No Minecraft objects — pure data, as Tier 1/2 ghosts would be.
 * Verdict criterion: 10k ghosts must tick in well under 1ms and save in well under 50ms
 * (Minecraft server tick budget = 50ms TOTAL; our share must be tiny).
 */
public class GhostCitizenBenchmark {

    enum Job { FARMER, BUILDER, MINER, LUMBERJACK, GUARD, ENGINEER, DOCTOR, TEACHER, MERCHANT, IDLE }
    enum State { HOME, COMMUTING, WORKING, EATING, SLEEPING, IDLE }

    static final class Ghost {
        long id;
        String name;
        Job job;
        int level;
        State state;
        double homeX, homeY, homeZ;
        double workX, workY, workZ;
        double posX, posY, posZ;
        float hunger, energy, morale, hygiene;
        int workProgress;
        int experienceLog;
        float innovation;
        short ageYears;
        int householdId;
        int inventorySlotsUsed;
        int[] schedule;
        boolean alive;
        float[] traits;

        Ghost(long id, Random r) {
            this.id = id;
            this.name = "Citizen_" + id;
            this.job = Job.values()[r.nextInt(Job.values().length)];
            this.level = 1 + r.nextInt(10);
            this.state = State.values()[r.nextInt(State.values().length)];
            this.homeX = r.nextDouble() * 8000; this.homeY = 70; this.homeZ = r.nextDouble() * 8000;
            this.workX = this.homeX + (r.nextDouble() - 0.5) * 600;
            this.workY = 70;
            this.workZ = this.homeZ + (r.nextDouble() - 0.5) * 600;
            this.posX = this.homeX; this.posY = 70; this.posZ = this.homeZ;
            this.hunger = r.nextFloat() * 100; this.energy = r.nextFloat() * 100;
            this.morale = r.nextFloat() * 100; this.hygiene = r.nextFloat() * 100;
            this.workProgress = r.nextInt(101);
            this.experienceLog = r.nextInt(10000);
            this.innovation = r.nextFloat() * 100;
            this.ageYears = (short) (16 + r.nextInt(50));
            this.householdId = r.nextInt(2000);
            this.inventorySlotsUsed = r.nextInt(36);
            this.schedule = new int[24];
            for (int i = 0; i < 24; i++) this.schedule[i] = r.nextInt(6);
            this.alive = true;
            this.traits = new float[]{r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()};
        }

        void tick(float dtHours) {
            if (!alive) return;
            hunger -= 2.5f * dtHours; if (hunger < 0) hunger = 0;
            energy -= 1.8f * dtHours; if (energy < 0) energy = 0;
            hygiene -= 1.2f * dtHours; if (hygiene < 0) hygiene = 0;
            float needStress = (hunger < 20 ? 1 : 0) + (energy < 20 ? 1 : 0) + (hygiene < 20 ? 1 : 0);
            morale += (needStress > 0 ? -3f : 0.5f) * dtHours;
            if (morale > 100) morale = 100; if (morale < 0) morale = 0;
            switch (state) {
                case COMMUTING -> {
                    double dx = workX - posX, dz = workZ - posZ;
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    double speed = 4.3 * dtHours * 20;
                    if (dist < speed) { posX = workX; posZ = workZ; state = State.WORKING; }
                    else { posX += dx / dist * speed; posZ += dz / dist * speed; }
                }
                case WORKING -> {
                    workProgress += (1 + level * 0.5f) * dtHours * 10;
                    if (workProgress >= 100) { workProgress = 0; experienceLog += 1 + level; }
                    if (energy < 15) state = State.EATING;
                }
                case EATING -> { hunger = Math.min(100, hunger + 40 * dtHours); if (hunger > 80) state = State.WORKING; }
                case HOME -> { if (energy < 20) state = State.SLEEPING; }
                case SLEEPING -> { energy = Math.min(100, energy + 50 * dtHours); if (energy > 90) state = State.IDLE; }
                default -> { if (hunger < 40) state = State.EATING; else if (morale > 70 && rGlobal.nextInt(100) < 2) state = State.COMMUTING; }
            }
            if (rGlobal.nextInt(100000) < 1) ageYears++;
            if (ageYears > 90 && rGlobal.nextInt(50) == 0) alive = false;
        }
    }

    static Random rGlobal = new Random(42);

    static void writeBinary(Ghost g, DataOutputStream out) throws IOException {
        out.writeLong(g.id);
        out.writeUTF(g.name);
        out.writeByte(g.job.ordinal());
        out.writeByte(g.level);
        out.writeByte(g.state.ordinal());
        out.writeDouble(g.homeX); out.writeDouble(g.homeY); out.writeDouble(g.homeZ);
        out.writeDouble(g.workX); out.writeDouble(g.workY); out.writeDouble(g.workZ);
        out.writeDouble(g.posX);  out.writeDouble(g.posY);  out.writeDouble(g.posZ);
        out.writeFloat(g.hunger); out.writeFloat(g.energy); out.writeFloat(g.morale); out.writeFloat(g.hygiene);
        out.writeInt(g.workProgress); out.writeInt(g.experienceLog); out.writeFloat(g.innovation);
        out.writeShort(g.ageYears); out.writeInt(g.householdId); out.writeInt(g.inventorySlotsUsed);
        for (int s : g.schedule) out.writeByte(s);
        out.writeBoolean(g.alive);
        for (float t : g.traits) out.writeFloat(t);
    }

    static StringBuilder jsonFor(Ghost g, StringBuilder sb) {
        sb.append("{\"id\":").append(g.id)
          .append(",\"name\":\"").append(g.name).append("\"")
          .append(",\"job\":\"").append(g.job).append("\"")
          .append(",\"lvl\":").append(g.level)
          .append(",\"st\":\"").append(g.state).append("\"")
          .append(",\"home\":[").append(g.homeX).append(",").append(g.homeY).append(",").append(g.homeZ).append("]")
          .append(",\"work\":[").append(g.workX).append(",").append(g.workY).append(",").append(g.workZ).append("]")
          .append(",\"pos\":[").append(g.posX).append(",").append(g.posY).append(",").append(g.posZ).append("]")
          .append(",\"needs\":{\"h\":").append(g.hunger).append(",\"e\":").append(g.energy)
          .append(",\"m\":").append(g.morale).append(",\"y\":").append(g.hygiene).append("}")
          .append(",\"wp\":").append(g.workProgress)
          .append(",\"xp\":").append(g.experienceLog)
          .append(",\"inn\":").append(g.innovation)
          .append(",\"age\":").append(g.ageYears)
          .append(",\"hh\":").append(g.householdId)
          .append(",\"inv\":").append(g.inventorySlotsUsed)
          .append(",\"alive\":").append(g.alive)
          .append(",\"traits\":[").append(g.traits[0]).append(",").append(g.traits[1]).append(",").append(g.traits[2]).append(",").append(g.traits[3]).append("]}");
        return sb;
    }

    public static void main(String[] args) throws Exception {
        int[] sizes = {1000, 10000, 50000};
        int ticks = 100;
        System.out.println("=== ATLC Spike B: ghost-citizen cost model ===");
        System.out.printf("JVM: %s | heap max: %d MB%n", System.getProperty("java.version"), Runtime.getRuntime().maxMemory() / 1048576);

        for (int n : sizes) {
            Ghost[] ghosts = new Ghost[n];
            for (int i = 0; i < n; i++) ghosts[i] = new Ghost(i, rGlobal);

            for (int t = 0; t < 20; t++) for (Ghost g : ghosts) g.tick(0.05f);

            long t0 = System.nanoTime();
            for (int t = 0; t < ticks; t++) for (Ghost g : ghosts) g.tick(0.05f);
            long t1 = System.nanoTime();
            double msPerTick = (t1 - t0) / 1e6 / ticks;
            double usPerCitizenPerTick = msPerTick * 1000 / n;

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            DataOutputStream dos = new DataOutputStream(baos);
            long s0 = System.nanoTime();
            dos.writeInt(n);
            for (Ghost g : ghosts) writeBinary(g, dos);
            dos.flush();
            long s1 = System.nanoTime();
            int binBytes = baos.size();

            StringBuilder sb = new StringBuilder(64 * n);
            long j0 = System.nanoTime();
            sb.append('[');
            for (int i = 0; i < n; i++) { if (i > 0) sb.append(','); jsonFor(ghosts[i], sb); }
            sb.append(']');
            long j1 = System.nanoTime();
            int jsonBytes = sb.length();

            System.out.printf("%n--- N = %d ghosts ---%n", n);
            System.out.printf("tick:   %.3f ms per full tick (%.3f us/citizen/tick)%n", msPerTick, usPerCitizenPerTick);
            System.out.printf("save BINARY: %.2f ms, %,d bytes (%.0f B/citizen)%n", (s1 - s0) / 1e6, binBytes, (double) binBytes / n);
            System.out.printf("save JSON:   %.2f ms, %,d bytes (%.0f B/citizen)%n", (j1 - j0) / 1e6, jsonBytes, (double) jsonBytes / n);
            System.out.printf("verdict @%d: tick fits 5ms budget? %s | save fits 50ms? %s%n",
                    n, msPerTick < 5 ? "YES" : (msPerTick < 20 ? "MARGINAL" : "NO"),
                    (s1 - s0) / 1e6 < 50 ? "YES" : "NO");
        }

        Runtime rt = Runtime.getRuntime();
        System.gc(); Thread.sleep(100);
        long usedBase = rt.totalMemory() - rt.freeMemory();
        int n2 = 100000;
        Ghost[] big = new Ghost[n2];
        for (int i = 0; i < n2; i++) big[i] = new Ghost(i, rGlobal);
        long usedAfter = rt.totalMemory() - rt.freeMemory();
        double bpc = (double) (usedAfter - usedBase) / n2;
        System.out.printf("%nmemory: ~%.0f bytes per ghost citizen (heap delta, rough)%n", bpc);
        System.out.printf("10k ~ %.1f MB | 50k ~ %.1f MB | 100k ~ %.1f MB heap%n",
                bpc * 10000 / 1048576.0, bpc * 50000 / 1048576.0, bpc * 100000 / 1048576.0);
    }
}
