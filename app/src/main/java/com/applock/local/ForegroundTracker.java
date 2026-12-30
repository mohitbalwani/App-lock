package com.applock.local;

final class ForegroundTracker {
    // State machine: an unlock belongs only to the current foreground app.
    enum Action { SHOW, REPLACE, HIDE, NONE }

    private String current;
    private String unlocked;
    private boolean showing;

    Action onForeground(String packageName, boolean locked) {
        boolean changed = !packageName.equals(current);
        if (changed) {
            current = packageName;
            unlocked = null;
        }
        boolean needsLock = locked && !packageName.equals(unlocked);
        if (needsLock && showing && changed) return Action.REPLACE;
        if (needsLock && !showing) {
            showing = true;
            return Action.SHOW;
        }
        if (!needsLock && showing) {
            showing = false;
            return Action.HIDE;
        }
        return Action.NONE;
    }

    boolean unlock(String packageName) {
        if (!showing || !packageName.equals(current)) return false;
        unlocked = packageName;
        showing = false;
        return true;
    }

    Action screenOff(boolean locked) {
        unlocked = null;
        if (current != null && locked && !showing) {
            showing = true;
            return Action.SHOW;
        }
        return Action.NONE;
    }

    String current() {
        return current;
    }

    /** The user left without unlocking. Forgetting the app makes its next appearance lock again. */
    void dismiss() {
        current = null;
        unlocked = null;
        showing = false;
    }

    void overlayFailed() {
        showing = false;
        unlocked = null;
    }
}
