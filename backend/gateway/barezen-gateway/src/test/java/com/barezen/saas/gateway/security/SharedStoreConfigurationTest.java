package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;

/**
 * Redis URL 解析：主机、端口、userinfo 密码与数据库号。
 */
class SharedStoreConfigurationTest {

    @Test
    void parsesHostPortDatabaseAndPassword() {
        RedisStandaloneConfiguration configuration = SharedStoreConfiguration.fromUrl(
                "redis://:pw-test@redis.example.com:6380/3");

        assertEquals("redis.example.com", configuration.getHostName());
        assertEquals(6380, configuration.getPort());
        assertEquals(3, configuration.getDatabase());
        assertEquals("pw-test", new String(configuration.getPassword().get()));
    }

    @Test
    void fallsBackToDefaults() {
        RedisStandaloneConfiguration configuration = SharedStoreConfiguration.fromUrl(
                "redis://redis.internal");

        assertEquals("redis.internal", configuration.getHostName());
        assertEquals(6379, configuration.getPort());
        assertEquals(0, configuration.getDatabase());
        assertTrue(configuration.getPassword().toOptional().isEmpty());
    }
}
