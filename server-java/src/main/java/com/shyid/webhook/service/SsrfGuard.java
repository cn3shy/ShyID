package com.shyid.webhook.service;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * SSRF guard for webhook URLs (design 5.5 / 10.1): HTTPS + hostname only,
 * every resolved address must be public. Redirects are disabled by the
 * caller. Known residual risk: DNS rebinding between resolution and connect
 * (no JDK hook to pin the address); production should egress via a proxy
 * with its own IP policy.
 */
final class SsrfGuard {

    private SsrfGuard() {
    }

    static URI check(String rawUrl) {
        URI uri;
        try {
            uri = URI.create(rawUrl);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("webhook URL 不合法");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("webhook 必须是 HTTPS");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("webhook 缺少主机名");
        }
        if (isIpLiteral(host)) {
            throw new IllegalArgumentException("webhook 不允许直接写 IP");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException ex) {
            throw new IllegalArgumentException("webhook 域名无法解析");
        }
        if (addresses.length == 0) {
            throw new IllegalArgumentException("webhook 域名无法解析");
        }
        for (InetAddress address : addresses) {
            if (!isPublic(address)) {
                throw new IllegalArgumentException("webhook 指向内网或保留地址");
            }
        }
        return uri;
    }

    private static boolean isIpLiteral(String host) {
        return host.matches("[0-9.]+") || host.contains(":");
    }

    private static boolean isPublic(InetAddress address) {
        return !address.isLoopbackAddress()
                && !address.isLinkLocalAddress()
                && !address.isSiteLocalAddress()
                && !address.isAnyLocalAddress()
                && !address.isMulticastAddress()
                && !isCarrierGradeNat(address)
                && !isDocumentationRange(address);
    }

    private static boolean isCarrierGradeNat(InetAddress address) {
        byte[] bytes = address.getAddress();
        return bytes.length == 4 && bytes[0] == 100 && (bytes[1] & 0xC0) == 64; // 100.64/10
    }

    private static boolean isDocumentationRange(InetAddress address) {
        byte[] bytes = address.getAddress();
        return bytes.length == 4 && bytes[0] == 192 && bytes[1] == 0 && bytes[2] == 2; // 192.0.2/24
    }
}
