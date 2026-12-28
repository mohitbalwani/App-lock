package com.applock.local;

import java.util.Arrays;

// State machine keeps setup confirmation separate from an unlock attempt.
final class PinEntry {
    static final int LENGTH = 4;
    enum Event { INCOMPLETE, CONFIRM, VERIFY, SAVE, MISMATCH }

    private final boolean setup;
    private final char[] entered = new char[LENGTH];
    private char[] first;
    private int count;

    PinEntry(boolean setup) {
        this.setup = setup;
    }

    Event add(char digit) {
        if (digit < '0' || digit > '9' || count == LENGTH) {
            throw new IllegalArgumentException("Expected a digit with room remaining.");
        }
        entered[count++] = digit;
        if (count < LENGTH) return Event.INCOMPLETE;
        if (!setup) return Event.VERIFY;
        if (first == null) {
            first = entered.clone();
            clearEntered();
            return Event.CONFIRM;
        }
        boolean matches = Arrays.equals(first, entered);
        Arrays.fill(first, '\0');
        first = null;
        if (matches) return Event.SAVE;
        clearEntered();
        return Event.MISMATCH;
    }

    void delete() {
        if (count > 0) entered[--count] = '\0';
    }

    int count() {
        return count;
    }

    char[] take() {
        if (count != LENGTH) throw new IllegalStateException("PIN entry is incomplete.");
        char[] result = entered.clone();
        clearEntered();
        return result;
    }

    void clear() {
        clearEntered();
        if (first != null) Arrays.fill(first, '\0');
        first = null;
    }

    private void clearEntered() {
        Arrays.fill(entered, '\0');
        count = 0;
    }

    static boolean isValidPin(char[] pin) {
        if (pin == null || pin.length != LENGTH) return false;
        for (char digit : pin) {
            if (digit < '0' || digit > '9') return false;
        }
        return true;
    }
}
