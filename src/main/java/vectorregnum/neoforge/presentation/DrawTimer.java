package vectorregnum.neoforge.presentation;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.loading.FMLEnvironment;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;
import vectorregnum.neoforge.VectorRegnumMod;

/** Development only: what a kind of drawing costs the graphics card and the processor: the mean of three seconds, and the worst frame. */
final class DrawTimer {
    private static final boolean ON = !FMLEnvironment.production;
    private final String name;
    private final int[] queries = new int[4];
    private int next;
    /** A frame that needs this long is told of on its own, with what the time went to. */
    private static final long SLOW = 8_000_000;
    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private long gpu, cpu, mostGpu, mostCpu, mostBuild, building, frames, said, started, ran, ranBuilding, collected, made, madeBuilding, madeHere, madeSince;

    DrawTimer(String name) { this.name = name; }

    private static long collected() {
        long sum = 0;
        for (var one : ManagementFactory.getGarbageCollectorMXBeans()) sum += one.getCollectionTime();
        return sum;
    }

    /** The processor begins to work on this frame's shapes. */
    void start() {
        if (!ON) return;
        collected = collected();
        made = THREADS.getCurrentThreadAllocatedBytes();
        if (madeSince == 0) madeSince = made;
        ran = THREADS.getCurrentThreadCpuTime();
        started = System.nanoTime();
    }

    /** The shapes are ready, and drawing begins. */
    void begin() {
        if (!ON) return;
        building = System.nanoTime() - started;
        ranBuilding = THREADS.getCurrentThreadCpuTime() - ran;
        madeBuilding += THREADS.getCurrentThreadAllocatedBytes() - made;
        if (queries[0] == 0) GL15.glGenQueries(queries);
        if (next >= queries.length) {
            long took = GL33.glGetQueryObjectui64(queries[next % queries.length], GL15.GL_QUERY_RESULT);
            gpu += took;
            mostGpu = Math.max(mostGpu, took);
        }
        GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, queries[next % queries.length]);
    }

    void end(int drawn) {
        if (!ON) return;
        GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
        next++;
        long took = System.nanoTime() - started, all = THREADS.getCurrentThreadAllocatedBytes();
        madeHere += all - made;
        cpu += took;
        // Time in which the thread did not run went to a pause or to other programs.
        if (took > SLOW) VectorRegnumMod.LOGGER.info("SLOW {}={} took_us={} ran_us={} building_us={} ran_building_us={} collecting_ms={}", name, drawn, took / 1000,
                (THREADS.getCurrentThreadCpuTime() - ran) / 1000, building / 1000, ranBuilding / 1000, collected() - collected);
        if (took > mostCpu) {
            mostCpu = took;
            mostBuild = building;
        }
        if (++frames < 60 || System.nanoTime() - said <= 3_000_000_000L) return;
        VectorRegnumMod.LOGGER.info("{}={} gpu_us={} cpu_us={} frames={} most_gpu_us={} most_cpu_us={} of_that_building_us={} garbage_kb={} building_kb={} of_all_kb={} fps={}", name, drawn, gpu / frames / 1000, cpu / frames / 1000, frames,
                mostGpu / 1000, mostCpu / 1000, mostBuild / 1000, madeHere / frames / 1024, madeBuilding / frames / 1024, (all - madeSince) / frames / 1024, Minecraft.getInstance().getFps());
        gpu = cpu = mostGpu = mostCpu = mostBuild = madeHere = madeBuilding = frames = 0;
        madeSince = all;
        said = System.nanoTime();
    }
}
