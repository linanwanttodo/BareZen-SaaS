package com.barezen.saas.common.core.error;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BareZenExceptionTest {

    @Test
    void keepsErrorCodeAndDetails() {
        BareZenException exception = new BareZenException(
                CommonErrorCode.INVALID_ARGUMENT, "字段校验失败", Map.of("name", "不能为空"));

        assertEquals("COMMON_INVALID_ARGUMENT", exception.errorCode().code());
        assertEquals("字段校验失败", exception.getMessage());
        assertEquals(Map.of("name", "不能为空"), exception.details());
    }

    @Test
    void detailsAreImmutable() {
        BareZenException exception = new BareZenException(CommonErrorCode.CONFLICT, "状态冲突");

        assertThrows(UnsupportedOperationException.class,
                () -> exception.details().put("status", "ACTIVE"));
    }

    @Test
    void errorCodesAreUnique() {
        Set<String> codes = new HashSet<>();
        for (CommonErrorCode value : CommonErrorCode.values()) {
            assertTrue(codes.add(value.code()), "错误码重复: " + value.code());
            assertTrue(value.defaultMessage() != null && !value.defaultMessage().isBlank());
        }
    }

    @Test
    void rejectsBlankMessage() {
        assertThrows(IllegalArgumentException.class,
                () -> new BareZenException(CommonErrorCode.INTERNAL_ERROR, " "));
    }
}
