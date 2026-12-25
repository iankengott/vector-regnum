package vectorregnum.neoforge.presentation;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import vectorregnum.neoforge.VectorRegnumMod;

/** Development only: how long whole frames take, and what Java collects meanwhile, told every ten seconds. */
final class FrameTimes {
    private static final long TELL = 10_000_000_000L;
    private static final long[] TOOK = new long[10_000];
    private static int frames;
    private static long last, said, collections, collecting;

    private FrameTimes() { }

    static void listen() {
        if (!FMLEnvironment.production) NeoForge.EVENT_BUS.addListener(FrameTimes::frame);
    }

    private static void frame(RenderFrameEvent.Pre event) {
        long now = System.nanoTime();
        if (last != 0 && frames < TOOK.length) TOOK[frames++] = now - last;
        last = now;
        if (now - said < TELL || frames < 10) return;
        long count = 0, spent = 0;
        for (var one : ManagementFactory.getGarbageCollectorMXBeans()) {
            count += one.getCollectionCount();
            spent += one.getCollectionTime();
        }
        Arrays.sort(TOOK, 0, frames);
        var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        VectorRegnumMod.LOGGER.info("FRAMES n={} half_us={} p95_us={} p99_us={} most_us={} over_33ms={} over_100ms={} heap_mb={} of_mb={} collections={} collecting_ms={}",
                frames, at(.5), at(.95), at(.99), at(1), over(33), over(100), heap.getUsed() >> 20, heap.getMax() >> 20, count - collections, spent - collecting);
        collections = count;
        collecting = spent;
        frames = 0;
        said = now;
    }

    private static long at(double share) { return TOOK[(int) Math.min(frames - 1, Math.round(share * frames))] / 1000; }

    private static int over(int millis) {
        int slow = 0;
        for (int i = frames - 1; i >= 0 && TOOK[i] > millis * 1_000_000L; i--) slow++;
        return slow;
    }
}
