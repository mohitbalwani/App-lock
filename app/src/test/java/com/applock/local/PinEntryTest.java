package com.applock.local;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PinEntryTest {
    @Test
    public void verifiesAutomaticallyAfterFourthDigitIncludingLeadingZero() {
        PinEntry entry = new PinEntry(false);
        assertEquals(PinEntry.Event.INCOMPLETE, entry.add('0'));
        assertEquals(PinEntry.Event.INCOMPLETE, entry.add('1'));
        assertEquals(PinEntry.Event.INCOMPLETE, entry.add('2'));
        assertEquals(PinEntry.Event.VERIFY, entry.add('3'));
        assertArrayEquals("0123".toCharArray(), entry.take());
        assertEquals(0, entry.count());
    }

    @Test
    public void setupRequiresMatchingConfirmation() {
        PinEntry entry = new PinEntry(true);
        for (char digit : "123".toCharArray()) entry.add(digit);
        assertEquals(PinEntry.Event.CONFIRM, entry.add('4'));
        for (char digit : "123".toCharArray()) entry.add(digit);
        assertEquals(PinEntry.Event.SAVE, entry.add('4'));
        assertArrayEquals("1234".toCharArray(), entry.take());
    }

    @Test
    public void mismatchedConfirmationRestartsSetup() {
        PinEntry entry = new PinEntry(true);
        for (char digit : "1234".toCharArray()) entry.add(digit);
        for (char digit : "123".toCharArray()) entry.add(digit);
        assertEquals(PinEntry.Event.MISMATCH, entry.add('5'));
        assertEquals(0, entry.count());
        for (char digit : "567".toCharArray()) entry.add(digit);
        assertEquals(PinEntry.Event.CONFIRM, entry.add('8'));
    }

    @Test
    public void deleteAndValidationAcceptOnlyFourAsciiDigits() {
        PinEntry entry = new PinEntry(false);
        entry.add('1');
        entry.delete();
        entry.delete();
        assertEquals(0, entry.count());
        assertTrue(PinEntry.isValidPin("0042".toCharArray()));
        assertFalse(PinEntry.isValidPin("123".toCharArray()));
        assertFalse(PinEntry.isValidPin("12a4".toCharArray()));
    }
}
