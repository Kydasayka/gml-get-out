package ru.gml.gmlbridge.util;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/** Shared daemon executors. Network work never runs on the render thread. */
public final class Executor {
    private static final AtomicInteger API_THREADS = new AtomicInteger();
    private static final ExecutorService API = Executors.newCachedThreadPool(new NamedFactory("gmlbridge-api-", true));

    private Executor() {
    }

    public static ExecutorService api() {
        return API;
    }

    public static ExecutorService fixed(String prefix, int threads, boolean daemon) {
        return Executors.newFixedThreadPool(Math.max(1, threads), new NamedFactory(prefix, daemon));
    }

    public static void shutdown(ExecutorService service) {
        if (service != null) {
            service.shutdownNow();
        }
    }

    public static final class NamedFactory implements ThreadFactory {
        private final String prefix;
        private final boolean daemon;
        private final AtomicInteger counter = new AtomicInteger();

        public NamedFactory(String prefix, boolean daemon) {
            this.prefix = prefix;
            this.daemon = daemon;
        }

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, prefix + counter.incrementAndGet());
            thread.setDaemon(daemon);
            thread.setUncaughtExceptionHandler((t, e) ->
                    org.slf4j.LoggerFactory.getLogger("gmlbridge").error("Uncaught error in {}", t.getName(), e));
            return thread;
        }
    }
}
