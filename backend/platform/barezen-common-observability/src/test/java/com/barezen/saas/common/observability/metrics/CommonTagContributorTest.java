package com.barezen.saas.common.observability.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.micrometer.core.instrument.Tag;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class CommonTagContributorTest {

    private static Map<String, String> tagMap(Iterable<Tag> tags) {
        return java.util.stream.StreamSupport.stream(tags.spliterator(), false)
                .collect(Collectors.toMap(Tag::getKey, Tag::getValue));
    }

    @Test
    void buildsTagsFromEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("spring.application.name", "barezen-identity-service");
        environment.setActiveProfiles("dev");

        Map<String, String> tags = tagMap(new CommonTagContributor(environment).tags());

        assertEquals("barezen-identity-service", tags.get("service"));
        assertEquals("dev", tags.get("environment"));
    }

    @Test
    void fallsBackToDefaultEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("spring.application.name", "barezen-tenant-service");

        Map<String, String> tags = tagMap(new CommonTagContributor(environment).tags());

        assertEquals("barezen-tenant-service", tags.get("service"));
        assertEquals("default", tags.get("environment"));
    }
}
