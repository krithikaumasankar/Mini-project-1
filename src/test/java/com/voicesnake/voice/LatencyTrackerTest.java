package com.voicesnake.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LatencyTrackerTest {

    @Test
    void emptyTrackerReportsZeros() {
        LatencyTracker tracker = new LatencyTracker();
        assertEquals(0, tracker.count());
        assertEquals(0.0, tracker.mean());
        assertEquals(0, tracker.percentile(95));
    }

    @Test
    void computesSummaryStatistics() {
        LatencyTracker tracker = new LatencyTracker();
        for (long sample : new long[] {100, 200, 300, 400, 500}) {
            tracker.record(sample);
        }

        assertEquals(5, tracker.count());
        assertEquals(300.0, tracker.mean());
        assertEquals(100, tracker.min());
        assertEquals(500, tracker.max());
        assertEquals(500, tracker.last());
        assertEquals(300, tracker.percentile(50));
        assertEquals(500, tracker.percentile(95));
    }

    @Test
    void dropsTheOldestSampleWhenFull() {
        LatencyTracker tracker = new LatencyTracker(3);
        tracker.record(10);
        tracker.record(20);
        tracker.record(30);
        tracker.record(40);

        assertEquals(3, tracker.count());
        assertEquals(20, tracker.min());
        assertEquals(40, tracker.max());
    }
}
