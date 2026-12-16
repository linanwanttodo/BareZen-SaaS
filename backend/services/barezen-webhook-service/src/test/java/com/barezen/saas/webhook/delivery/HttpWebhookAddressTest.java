package com.barezen.saas.webhook.delivery;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import org.junit.jupiter.api.Test;

/**
 * Webhook 出站地址：保留网段与云元数据地址必须拒绝。
 */
class HttpWebhookAddressTest {

    private static InetAddress ip(String value) throws Exception {
        return InetAddress.getByName(value);
    }

    @Test
    void rejectsReservedAndMetadataRanges() throws Exception {
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("100.64.0.1")));
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("100.100.100.200")));
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("192.0.0.1")));
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("198.18.0.1")));
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("240.0.0.1")));
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("0.0.0.1")));
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("127.0.0.1")));
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("10.0.0.1")));
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("172.16.0.1")));
        assertTrue(HttpWebhookSender.isPrivateAddress(ip("192.168.1.1")));
    }

    @Test
    void allowsPublicAddresses() throws Exception {
        assertFalse(HttpWebhookSender.isPrivateAddress(ip("8.8.8.8")));
        assertFalse(HttpWebhookSender.isPrivateAddress(ip("203.0.113.1")));
        assertFalse(HttpWebhookSender.isPrivateAddress(ip("1.1.1.1")));
    }
}
