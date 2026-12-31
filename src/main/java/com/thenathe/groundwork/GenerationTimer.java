package com.thenathe.groundwork;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Optional timing of Groundwork's own work during world generation, for tuning. Off unless the JVM is started with
 * {@code -Dgroundwork.timing=true}; then a summary is logged at most every 30 seconds.
 */
public final class GenerationTimer {
    public static final boolean ENABLED = Boolean.getBoolean("groundwork.timing");
    private static final long NANOS_BETWEEN_REPORTS = 30_000_000_000L;
    private static final AtomicLong NEXT_REPORT = new AtomicLong();

    /**
     * The kinds of work that are timed. Each keeps its own running total. Some lie inside others: reading heights
     * is part of nearly everything, and {@code HEIGHT_CHECKS} (reading columns again to check a lattice) is part
     * of {@code HEIGHTS}.
     */
    public enum Part {
        HEIGHTS, HEIGHT_CHECKS, PROFILES, PLAN, CENSUS, FINISH, LAYOUT, ENTRANCES;

        private final LongAdder nanosSpent = new LongAdder();
        private final LongAdder timesRun = new LongAdder();

        /** Books the time that has passed since {@code began}, a reading of {@link GenerationTimer#now()}. */
        public void addSince(long began) {
            if (!ENABLED) {
                return;
            }
            long now = System.nanoTime();
            this.nanosSpent.add(now - began);
            this.timesRun.increment();
            reportIfDue(now);
        }
    }

    private GenerationTimer() {
    }

    /** The clock reading a piece of work begins with; costs nothing while timing is off. */
    public static long now() {
        return ENABLED ? System.nanoTime() : 0L;
    }

    private static void reportIfDue(long now) {
        long due = NEXT_REPORT.get();
        if (now >= due && NEXT_REPORT.compareAndSet(due, now + NANOS_BETWEEN_REPORTS)) {
            Groundwork.LOGGER.info("{}", summary());
        }
    }

    /** The totals so far, as time and number of runs per part. */
    public static String summary() {
        StringBuilder line = new StringBuilder("Groundwork timing:");
        for (Part part : Part.values()) {
            line.append(' ').append(part.name().toLowerCase()).append(' ')
                    .append(part.nanosSpent.sum() / 1_000_000L).append(" ms / ")
                    .append(part.timesRun.sum()).append(',');
        }
        return line.toString();
    }
}
