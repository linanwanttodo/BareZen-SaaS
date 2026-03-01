package com.barezen.saas.common.test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SensitiveDataAssertionsTest {

    @Test
    void allowsSafeText() {
        assertDoesNotThrow(() -> SensitiveDataAssertions.assertNoSensitiveData(
                "{\"service\":\"barezen-identity-service\",\"status\":\"UP\"}"));
    }

    @Test
    void rejectsConnectionStrings() {
        assertThrows(AssertionError.class, () -> SensitiveDataAssertions.assertNoSensitiveData(
                "jdbc:postgresql://127.0.0.1:5432/identity_db"));
    }

    @Test
    void rejectsAuthorizationHeader() {
        assertThrows(AssertionError.class, () -> SensitiveDataAssertions.assertNoSensitiveData(
                "Authorization: Bearer abc.def.ghi"));
    }

    @Test
    void rejectsPaymentCardFields() {
        assertThrows(AssertionError.class, () -> SensitiveDataAssertions.assertNoSensitiveData(
                "{\"card_number\":\"4111111111111111\"}"));
    }
}
