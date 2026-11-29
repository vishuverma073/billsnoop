package com.billsnoop.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {

    @Test
    void correctPasswordVerifiesAndWrongOneDoesNot() {
        String hash = PasswordHasher.hash("s3cret-pass");
        assertTrue(PasswordHasher.verify("s3cret-pass", hash));
        assertFalse(PasswordHasher.verify("s3cret-pasS", hash));
    }

    @Test
    void hashNeverContainsThePasswordAndIsSalted() {
        String first = PasswordHasher.hash("s3cret-pass");
        String second = PasswordHasher.hash("s3cret-pass");
        assertFalse(first.contains("s3cret-pass"));
        assertNotEquals(first, second);
    }

    @Test
    void malformedStoredValuesNeverVerify() {
        assertFalse(PasswordHasher.verify("x", "!"));
        assertFalse(PasswordHasher.verify("x", "password123"));
        assertFalse(PasswordHasher.verify("x", "pbkdf2$abc$###$###"));
        assertFalse(PasswordHasher.verify("x", null));
    }
}
