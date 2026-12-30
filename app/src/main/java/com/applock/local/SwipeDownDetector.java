package com.applock.local;

/**
 * Recognises a swipe down from the top edge, the gesture that normally opens the notification shade.
 * Kept free of Android types so the thresholds can be unit tested without a device.
 */
final class SwipeDownDetector {
    private final float edgeHeight;
    private final float minDistance;
    private float startX;
    private float startY;
    private boolean tracking;

    SwipeDownDetector(float edgeHeight, float minDistance) {
        this.edgeHeight = edgeHeight;
        this.minDistance = minDistance;
    }

    void down(float x, float y) {
        startX = x;
        startY = y;
        tracking = y <= edgeHeight;
    }

    /** Returns true once per gesture, when the finger has moved far enough and mostly downwards. */
    boolean move(float x, float y) {
        float distance = y - startY;
        if (!tracking || distance < minDistance || distance <= Math.abs(x - startX)) return false;
        tracking = false;
        return true;
    }

    void cancel() {
        tracking = false;
    }
}
