package net.unbeta.content.lag;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The lag reporter. While the server is stuck on a tick for more than {@link #SLOW_MS} ms, a watcher thread looks at
 * what the server thread is doing every {@link #SAMPLE_MS} ms. When the slow stretch has lasted {@link #REPORT_MS} ms
 * or more in total, one report goes to the log ("Unbeta lag report"), naming what took the time, so a long freeze
 * can be traced to its cause from a player's log. It costs nothing while the server keeps up.
 */
public final class LagReport {

    private LagReport() {}

    private static final Logger LOG = LoggerFactory.getLogger("Unbeta Lag");
    private static final long SLOW_MS = 100, SAMPLE_MS = 25, REPORT_MS = 2000, QUIET_MS = 3000;
    /** Frames kept from the top of each sampled stack. */
    private static final int DEPTH = 10;

    private static volatile Thread serverThread;
    private static volatile long tickStart;
    private static volatile boolean running;

    public static void register() {
        ServerTickEvents.START_SERVER_TICK.register(server -> {
            serverThread = Thread.currentThread();
            tickStart = System.nanoTime();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> tickStart = 0L);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> start());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> running = false);
    }

    private static void start() {
        if (running) return;
        running = true;
        Thread watcher = new Thread(LagReport::watch, "Unbeta lag reporter");
        watcher.setDaemon(true);
        watcher.start();
    }

    private static void watch() {
        Map<String, Integer> counts = new HashMap<>();
        int samples = 0;
        long slowSince = 0L, lastSlow = 0L, longestTick = 0L;
        while (running) {
            try {
                Thread.sleep(SAMPLE_MS);
            } catch (InterruptedException e) {
                return;
            }
            long now = System.nanoTime();
            long start = tickStart;
            Thread thread = serverThread;
            long tickMs = start == 0L ? 0L : (now - start) / 1_000_000L;
            if (thread != null && tickMs > SLOW_MS) {
                if (slowSince == 0L) slowSince = now;
                lastSlow = now;
                longestTick = Math.max(longestTick, tickMs);
                counts.merge(describe(thread.getStackTrace()), 1, Integer::sum);
                samples++;
            } else if (slowSince != 0L && (now - lastSlow) / 1_000_000L > QUIET_MS) {
                // The slow stretch is over: report it if it was long enough to notice.
                long spanMs = (lastSlow - slowSince) / 1_000_000L;
                if (samples * SAMPLE_MS >= REPORT_MS) report(counts, samples, spanMs, longestTick);
                counts.clear();
                samples = 0;
                slowSince = 0L;
                longestTick = 0L;
            }
        }
    }

    /** The top of the stack (where the time goes) and, below it, the mods on the way there (who asked for it). */
    private static String describe(StackTraceElement[] stack) {
        StringBuilder sb = new StringBuilder();
        int kept = 0, mods = 0;
        for (StackTraceElement e : stack) {
            String cls = e.getClassName();
            boolean plumbing = cls.startsWith("java.") || cls.startsWith("jdk.") || cls.startsWith("sun.");
            if (kept == 0 && plumbing) continue;
            boolean mod = !plumbing && !cls.startsWith("net.minecraft.") && !cls.startsWith("com.mojang.");
            boolean top = kept < DEPTH;
            if (!top && !(mod && mods < 6)) continue;
            if (sb.length() > 0) sb.append(top ? " < " : " << ");
            sb.append(cls.substring(cls.lastIndexOf('.') + 1)).append('.').append(e.getMethodName());
            if (!top) mods++;
            kept++;
        }
        return sb.toString();
    }

    private static void report(Map<String, Integer> counts, int samples, long spanMs, long longestTick) {
        List<Map.Entry<String, Integer>> top = counts.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue())).limit(5).toList();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Unbeta lag report: the server was slow for about %.1f s (longest tick %.1f s). What it was doing:",
                spanMs / 1000.0, longestTick / 1000.0));
        for (Map.Entry<String, Integer> e : top) {
            sb.append(String.format("%n  %d%% %s", e.getValue() * 100 / Math.max(1, samples), e.getKey()));
        }
        LOG.warn(sb.toString());
    }
}
