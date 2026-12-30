package com.applock.local;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SwipeDownDetectorTest {
    private final SwipeDownDetector detector = new SwipeDownDetector(50, 40);

    @Test
    public void firesOncePerSwipeFromTheTopEdge() {
        detector.down(100, 10);
        assertFalse(detector.move(100, 40));
        assertTrue(detector.move(105, 60));
        assertFalse(detector.move(105, 200));
    }

    @Test
    public void ignoresSwipesFromBelowTheEdgeAndSidewaysSwipes() {
        detector.down(100, 51);
        assertFalse(detector.move(100, 300));
        detector.down(100, 10);
        assertFalse(detector.move(200, 60));
    }

    @Test
    public void ignoresCancelledSwipes() {
        detector.down(100, 10);
        detector.cancel();
        assertFalse(detector.move(100, 300));
    }
}
