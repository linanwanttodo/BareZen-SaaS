package com.barezen.saas.contracts.api.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlatformContractsTest {

    private static final Instant NOW = Instant.parse("2026-11-27T08:00:00Z");

    @Test
    void buildsServiceStatusResponse() {
        List<ServiceStatusItem> items = new ArrayList<>();
        items.add(new ServiceStatusItem("barezen-gateway", PlatformServiceStatus.UP, NOW));

        ServiceStatusResponse response = new ServiceStatusResponse(items, NOW);
        items.clear();

        assertEquals(1, response.services().size());
        assertThrows(UnsupportedOperationException.class,
                () -> response.services().add(new ServiceStatusItem("barezen-identity-service",
                        PlatformServiceStatus.UP, NOW)));
    }

    @Test
    void rejectsInvalidServiceName() {
        assertThrows(IllegalArgumentException.class,
                () -> new ServiceStatusItem("identity", PlatformServiceStatus.UP, NOW));
        assertThrows(IllegalArgumentException.class,
                () -> new ServiceStatusItem("barezen-Identity", PlatformServiceStatus.UP, NOW));
    }

    @Test
    void environmentRequiresHttpUrls() {
        assertThrows(IllegalArgumentException.class,
                () -> new PlatformEnvironmentResponse("dev", "127.0.0.1:8080", "http://127.0.0.1:5176"));
        assertEquals("dev", new PlatformEnvironmentResponse(
                "dev", "http://127.0.0.1:8080", "http://127.0.0.1:5176").environment());
    }

    @Test
    void serviceInfoAllowsUnknownDatabaseDetailsButRejectsNegativeCounts() {
        ServiceInfoResponse info = new ServiceInfoResponse(
                "barezen-identity-service", "1.0.0-SNAPSHOT", "dev", NOW,
                null, null, null, null, 0, 0);
        assertTrue(info.databaseProduct() == null);

        assertThrows(IllegalArgumentException.class,
                () -> new ServiceInfoResponse("barezen-identity-service", "1.0.0-SNAPSHOT", "dev", NOW,
                        null, null, null, null, -1, 0));
    }
}
