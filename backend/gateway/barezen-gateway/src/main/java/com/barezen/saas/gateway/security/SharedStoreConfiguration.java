package com.barezen.saas.gateway.security;

import java.net.URI;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;

/**
 * 开放 API 共享存储装配。
 *
 * <p>配置 {@code barezen.redis.url} 时使用 Redis 共享 nonce 去重与限流计数，
 * 多网关实例共用一份状态；未配置时退回单实例内存实现，dev 环境不依赖 Redis。</p>
 *
 * <p>URL 可以携带 userinfo 形式的密码，密码不落在独立配置项里。</p>
 */
@Configuration
public class SharedStoreConfiguration {

    @Bean
    @ConditionalOnExpression("'${barezen.redis.url:}' != ''")
    public LettuceConnectionFactory redisConnectionFactory(
            @Value("${barezen.redis.url}") String url) {
        RedisStandaloneConfiguration configuration = fromUrl(url);
        LettuceConnectionFactory factory = new LettuceConnectionFactory(configuration);
        factory.afterPropertiesSet();
        return factory;
    }

    @Bean
    @ConditionalOnExpression("'${barezen.redis.url:}' != ''")
    public ReactiveStringRedisTemplate reactiveStringRedisTemplate(
            LettuceConnectionFactory redisConnectionFactory) {
        return new ReactiveStringRedisTemplate(redisConnectionFactory);
    }

    @Bean
    public NonceStore nonceStore(ObjectProvider<ReactiveStringRedisTemplate> template) {
        ReactiveStringRedisTemplate redis = template.getIfAvailable();
        return redis == null ? new InMemoryNonceStore() : new RedisNonceStore(redis);
    }

    @Bean
    public RateLimitStore rateLimitStore(ObjectProvider<ReactiveStringRedisTemplate> template) {
        ReactiveStringRedisTemplate redis = template.getIfAvailable();
        return redis == null ? new InMemoryRateLimitStore() : new RedisRateLimitStore(redis);
    }

    static RedisStandaloneConfiguration fromUrl(String url) {
        URI uri = URI.create(url.trim());
        RedisStandaloneConfiguration configuration = new RedisStandaloneConfiguration(
                uri.getHost(), uri.getPort() > 0 ? uri.getPort() : 6379);
        String userInfo = uri.getUserInfo();
        if (userInfo != null && !userInfo.isBlank()) {
            String secret = userInfo.startsWith(":") ? userInfo.substring(1) : userInfo;
            if (!secret.isBlank()) {
                configuration.setPassword(RedisPassword.of(secret));
            }
        }
        String path = uri.getPath();
        if (path != null && path.length() > 1) {
            try {
                configuration.setDatabase(Integer.parseInt(path.substring(1)));
            } catch (NumberFormatException ignored) {
                // 数据库号不合法时使用默认 0 号库
            }
        }
        return configuration;
    }
}