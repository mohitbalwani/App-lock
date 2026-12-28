package com.applock.local;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PasswordHashTest {
    @Test
    public void verifiesCorrectPasswordAndRejectsWrongPassword() throws Exception {
        byte[] salt = PasswordHash.newSalt();
        byte[] hash = PasswordHash.derive("correct horse".toCharArray(), salt);
        assertTrue(PasswordHash.matches("correct horse".toCharArray(), salt, hash));
        assertFalse(PasswordHash.matches("wrong horse".toCharArray(), salt, hash));
    }

    @Test
    public void distinctSaltsDoNotVerifyTheSameHash() throws Exception {
        byte[] salt = PasswordHash.newSalt();
        byte[] otherSalt = salt.clone();
        otherSalt[0] ^= 1;
        byte[] hash = PasswordHash.derive("password".toCharArray(), salt);
        assertFalse(PasswordHash.matches("password".toCharArray(), otherSalt, hash));
    }
}
