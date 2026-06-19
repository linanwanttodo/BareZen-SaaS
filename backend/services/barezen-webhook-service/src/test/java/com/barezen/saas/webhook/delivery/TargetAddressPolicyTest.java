package com.barezen.saas.webhook.delivery;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.webhook.delivery.HttpWebhookSender.TargetAddressPolicy;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * 投递目标地址安全策略测试。
 *
 * <p>解析结果全部由用例给定的地址字面量提供（数字字面量不经 DNS 查询），
 * 测试过程不访问真实网络。</p>
 */
class TargetAddressPolicyTest {

    private static final InetAddress PUBLIC_V4 = literal("93.184.216.34");
    private static final InetAddress PUBLIC_V6 = literal("2001:db8::1");
    private static final InetAddress LOOPBACK = literal("127.0.0.1");
    private static final InetAddress LOOPBACK_V6 = literal("::1");
    private static final InetAddress ANY_LOCAL = literal("0.0.0.0");
    private static final InetAddress SITE_LOCAL = literal("10.1.2.3");
    private static final InetAddress LINK_LOCAL = literal("169.254.169.254");
    private static final InetAddress MULTICAST = literal("224.0.0.1");
    private static final InetAddress UNIQUE_LOCAL = literal("fd12::1");
    private static final InetAddress IPV4_MAPPED_SITE_LOCAL = literal("::ffff:10.1.2.3");

    @Test
    void rejectsMissingOrBlankHost() {
        assertBlocked(null);
        assertBlocked("   ");
    }

    @Test
    void rejectsLocalhostNamesWithoutLookup() {
        assertBlocked("localhost");
        assertBlocked("hook.localhost");
    }

    @Test
    void rejectsIpv4ReservedTargets() {
        assertBlockedWith("127.0.0.1", LOOPBACK);
        assertBlockedWith("0.0.0.0", ANY_LOCAL);
        assertBlockedWith("10.1.2.3", SITE_LOCAL);
        assertBlockedWith("169.254.169.254", LINK_LOCAL);
        assertBlockedWith("224.0.0.1", MULTICAST);
    }

    @Test
    void rejectsIpv6ReservedTargets() {
        assertBlockedWith("::1", LOOPBACK_V6);
        // IPv6 唯一本地地址 fc00::/7 不被 JDK 的判定位覆盖，必须显式拒绝
        assertBlockedWith("fd12::1", UNIQUE_LOCAL);
        assertBlockedWith("::ffff:10.1.2.3", IPV4_MAPPED_SITE_LOCAL);
    }

    @Test
    void rejectsZoneScopedAndBracketedIpv6Hosts() {
        assertBlockedWith("fd12::1%eth0", UNIQUE_LOCAL);
        assertBlockedWith("[fd12::1]", LOOPBACK_V6);
    }

    @Test
    void rejectsUnresolvableHost() {
        assertTrue(unresolvablePolicy().hasDisallowedAddress("webhook.invalid"));
    }

    @Test
    void rejectsEmptyResolution() {
        assertTrue(policyFor().hasDisallowedAddress("webhook.invalid"));
    }

    @Test
    void rejectsWhenAnyResolvedAddressIsPrivate() {
        // 只看第一个解析结果会放过后续的内网地址
        assertTrue(policyFor(LOOPBACK, PUBLIC_V6)
                .hasDisallowedAddress("webhook.invalid"));
        assertTrue(policyFor(PUBLIC_V4, SITE_LOCAL)
                .hasDisallowedAddress("webhook.invalid"));
    }

    @Test
    void allowsPurelyPublicHost() {
        assertFalse(policyFor(PUBLIC_V4).hasDisallowedAddress("93.184.216.34"));
        assertFalse(policyFor(PUBLIC_V6).hasDisallowedAddress("2001:db8::1"));
    }

    @Test
    void allowsMultiplePublicAddresses() {
        assertFalse(policyFor(PUBLIC_V4, PUBLIC_V6)
                .hasDisallowedAddress("webhook.invalid"));
    }

    private void assertBlocked(String host) {
        assertTrue(policyFor(SITE_LOCAL).hasDisallowedAddress(host), "应拒绝: " + host);
    }

    private void assertBlockedWith(String host, InetAddress resolvedTo) {
        assertTrue(policyFor(resolvedTo).hasDisallowedAddress(host), "应拒绝: " + host);
    }

    private static TargetAddressPolicy unresolvablePolicy() {
        return TargetAddressPolicy.of(new TargetAddressPolicy.AddressLookup() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                throw new UnknownHostException(host);
            }
        });
    }

    private static TargetAddressPolicy policyFor(InetAddress... addresses) {
        InetAddress[] resolved = Arrays.stream(addresses).toArray(InetAddress[]::new);
        return TargetAddressPolicy.of(host -> resolved);
    }

    private static InetAddress literal(String host) {
        try {
            return InetAddress.getByName(host);
        } catch (UnknownHostException exception) {
            throw new IllegalStateException("地址字面量不可解析: " + host, exception);
        }
    }
}