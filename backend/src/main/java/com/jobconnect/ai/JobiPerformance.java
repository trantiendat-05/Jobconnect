package com.jobconnect.ai;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Request-local timings only: no question, user ID, source contents or credentials. */
public final class JobiPerformance {
    private static final ThreadLocal<Sample> CURRENT = new ThreadLocal<>();
    private JobiPerformance() { }
    public static Sample start() { var sample = new Sample(); CURRENT.set(sample); return sample; }
    public static <T> T measure(String name, Supplier<T> action) {
        long start = System.nanoTime();
        try { return action.get(); } finally { record(name, System.nanoTime() - start); }
    }
    public static void record(String name, long nanos) {
        var sample = CURRENT.get();
        if (sample != null && name.matches("[a-z_]{1,32}")) sample.parts.merge(name, Math.max(0, nanos), Long::sum);
    }
    public static final class Sample implements AutoCloseable {
        private final long start = System.nanoTime();
        private final Map<String, Long> parts = new LinkedHashMap<>();
        public String header() {
            var values = new LinkedHashMap<>(parts); values.put("total", System.nanoTime() - start);
            return values.entrySet().stream().map(e -> e.getKey() + ";dur=" + String.format(Locale.ROOT, "%.1f", e.getValue() / 1_000_000d)).collect(Collectors.joining(", "));
        }
        @Override public void close() { if (CURRENT.get() == this) CURRENT.remove(); }
    }
}
