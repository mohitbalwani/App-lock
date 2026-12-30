package com.applock.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ForegroundTrackerTest {
    @Test
    public void locksAgainAfterLeavingAndReturning() {
        ForegroundTracker tracker = new ForegroundTracker();
        assertEquals(ForegroundTracker.Action.SHOW, tracker.onForeground("chat", true));
        assertTrue(tracker.unlock("chat"));
        assertEquals(ForegroundTracker.Action.NONE, tracker.onForeground("chat", true));
        assertEquals(ForegroundTracker.Action.NONE, tracker.onForeground("home", false));
        assertEquals(ForegroundTracker.Action.SHOW, tracker.onForeground("chat", true));
    }

    @Test
    public void hidesLockWhenLeavingAndRejectsLateUnlock() {
        ForegroundTracker tracker = new ForegroundTracker();
        tracker.onForeground("chat", true);
        assertEquals(ForegroundTracker.Action.HIDE, tracker.onForeground("home", false));
        assertFalse(tracker.unlock("chat"));
        assertEquals(ForegroundTracker.Action.SHOW, tracker.onForeground("chat", true));
    }

    @Test
    public void switchingBetweenLockedAppsDoesNotAcceptOldPasswordResult() {
        ForegroundTracker tracker = new ForegroundTracker();
        tracker.onForeground("chat", true);
        assertEquals(ForegroundTracker.Action.REPLACE, tracker.onForeground("mail", true));
        assertFalse(tracker.unlock("chat"));
        assertTrue(tracker.unlock("mail"));
    }

    @Test
    public void screenOffRelocksAnUnlockedApp() {
        ForegroundTracker tracker = new ForegroundTracker();
        tracker.onForeground("chat", true);
        tracker.unlock("chat");
        assertEquals(ForegroundTracker.Action.SHOW, tracker.screenOff(true));
        assertFalse(tracker.unlock("other"));
    }

    @Test
    public void dismissingWithoutUnlockingLocksTheSameAppAgain() {
        ForegroundTracker tracker = new ForegroundTracker();
        tracker.onForeground("chat", true);
        tracker.dismiss();
        assertFalse(tracker.unlock("chat"));
        assertEquals(ForegroundTracker.Action.NONE, tracker.onForeground("home", false));
        assertEquals(ForegroundTracker.Action.SHOW, tracker.onForeground("chat", true));
    }
}
