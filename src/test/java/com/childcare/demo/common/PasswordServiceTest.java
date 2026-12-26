package com.childcare.demo.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordServiceTest {
    private final PasswordService service = new PasswordService();

    @Test
    void hashCanBeVerified() {
        String hash = service.hash("123456");
        assertTrue(hash.startsWith("pbkdf2$"));
        assertTrue(service.matches("123456", hash));
    }

    @Test
    void wrongPasswordRejected() {
        String hash = service.hash("123456");
        assertFalse(service.matches("654321", hash));
    }

    @Test
    void samePasswordUsesDifferentSalt() {
        String h1 = service.hash("123456");
        String h2 = service.hash("123456");
        assertNotEquals(h1, h2);
        assertTrue(service.matches("123456", h1));
        assertTrue(service.matches("123456", h2));
    }

    @Test
    void malformedHashRejected() {
        assertFalse(service.matches("123456", "not-a-hash"));
        assertFalse(service.matches("123456", ""));
        assertFalse(service.matches(null, ""));
    }
}
