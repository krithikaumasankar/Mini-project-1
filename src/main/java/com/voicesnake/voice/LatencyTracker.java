package com.voicesnake.voice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Rolling latency statistics, used both by the on-screen HUD and the benchmark report. */
public final class LatencyTracker {

    private final int capacity;
    private final List<Long> samples = new ArrayList<>();
    private long last;

    public LatencyTracker() {
        this(200);
    }

    public LatencyTracker(int capacity) {
        this.capacity = capacity;
    }

    public synchronized void record(long millis) {
        last = millis;
        samples.add(millis);
        if (samples.size() > capacity) {
            samples.remove(0);
        }
    }

    public synchronized int count() {
        return samples.size();
    }

    public synchronized long last() {
        return last;
    }

    public synchronized double mean() {
        if (samples.isEmpty()) {
            return 0;
        }
        long total = 0;
        for (long sample : samples) {
            total += sample;
        }
        return (double) total / samples.size();
    }

    public synchronized long min() {
        return samples.isEmpty() ? 0 : Collections.min(samples);
    }

    public synchronized long max() {
        return samples.isEmpty() ? 0 : Collections.max(samples);
    }

    /** Nearest-rank percentile, e.g. {@code percentile(95)}. */
    public synchronized long percentile(double percent) {
        if (samples.isEmpty()) {
            return 0;
        }
        List<Long> sorted = new ArrayList<>(samples);
        Collections.sort(sorted);
        int rank = (int) Math.ceil(percent / 100.0 * sorted.size());
        int index = Math.min(Math.max(rank - 1, 0), sorted.size() - 1);
        return sorted.get(index);
    }

    public synchronized void reset() {
        samples.clear();
        last = 0;
    }
}
