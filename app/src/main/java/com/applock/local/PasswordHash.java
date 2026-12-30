package com.applock.local;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class PasswordHash {
    /** Cost of hashes saved before the iteration count was stored, including legacy passwords. */
    static final int LEGACY_ITERATIONS = 210_000;
    /**
     * Cost of PIN hashes, kept low so that unlocking feels instant. A four-digit PIN has only 10,000
     * values, so a slow hash barely delays someone who has copied the hash. Guessing on the phone is
     * limited by the lockout in {@link PasswordStore}, and the hash is kept in app-private storage.
     * TODO: Bind the hash to a non-exportable Android Keystore HMAC key to prevent offline guessing.
     * This needs a recovery path first, because losing that key would lock the user out.
     */
    static final int PIN_ITERATIONS = 5_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;

    private PasswordHash() {}

    static byte[] newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        return salt;
    }

    static byte[] derive(char[] password, byte[] salt, int iterations)
            throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    static boolean matches(char[] password, byte[] salt, int iterations, byte[] expected)
            throws GeneralSecurityException {
        byte[] actual = derive(password, salt, iterations);
        try {
            return MessageDigest.isEqual(actual, expected);
        } finally {
            Arrays.fill(actual, (byte) 0);
        }
    }
}
