package eu.frigo.dispensa.sync.webdav.client;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;

import okhttp3.HttpUrl;

/**
 * Enforces transport security for WebDAV URLs:
 * <ul>
 *     <li>{@code https://} is always allowed.</li>
 *     <li>{@code http://} (cleartext) is allowed ONLY for local/private network addresses
 *         (loopback, RFC 1918 private IPv4, link-local, IPv6 ULA, and local LAN hostnames
 *         such as {@code localhost}, {@code *.local}, {@code *.lan}, {@code *.home.arpa}).</li>
 * </ul>
 */
public final class WebDavUrlPolicy {

    public enum ValidationResult {
        ALLOWED,
        INVALID_URL,
        CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST
    }

    private WebDavUrlPolicy() {}

    public static ValidationResult validate(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return ValidationResult.INVALID_URL;
        }
        HttpUrl parsed = HttpUrl.parse(rawUrl.trim());
        if (parsed == null) {
            return ValidationResult.INVALID_URL;
        }
        return validate(parsed);
    }

    public static ValidationResult validate(HttpUrl url) {
        if (url == null) {
            return ValidationResult.INVALID_URL;
        }
        if (url.isHttps()) {
            return ValidationResult.ALLOWED;
        }
        if (!"http".equalsIgnoreCase(url.scheme())) {
            return ValidationResult.INVALID_URL;
        }
        return isLocalHost(url.host())
                ? ValidationResult.ALLOWED
                : ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST;
    }

    public static boolean isAllowed(String rawUrl) {
        return validate(rawUrl) == ValidationResult.ALLOWED;
    }

    public static boolean isAllowed(HttpUrl url) {
        return validate(url) == ValidationResult.ALLOWED;
    }

    /**
     * Checks whether the given host string (as returned by {@link HttpUrl#host()})
     * represents a local/private network host.
     */
    public static boolean isLocalHost(String host) {
        if (host == null) {
            return false;
        }
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return false;
        }
        if (normalized.startsWith("[") && normalized.endsWith("]")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        while (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.isEmpty()) {
            return false;
        }

        // Check numeric IPv4 literal without triggering DNS
        byte[] ipv4 = parseIpv4Literal(normalized);
        if (ipv4 != null) {
            return isLocalIpv4Bytes(ipv4);
        }

        // Check numeric IPv6 literal without triggering DNS
        if (normalized.contains(":")) {
            int zoneIndex = normalized.indexOf('%');
            String ipPart = zoneIndex >= 0 ? normalized.substring(0, zoneIndex) : normalized;
            try {
                InetAddress addr = InetAddress.getByName(ipPart);
                return isLocalAddress(addr);
            } catch (UnknownHostException e) {
                return false;
            }
        }

        // Local hostnames (DNS resolution is also verified by WebDavClient's network interceptor)
        if ("localhost".equals(normalized) || normalized.endsWith(".localhost")) {
            return true;
        }
        if (normalized.endsWith(".local")
                || normalized.endsWith(".lan")
                || normalized.endsWith(".home.arpa")) {
            return true;
        }
        // Single-label LAN hostnames (e.g. "nas", "raspberrypi") without dots
        return !normalized.contains(".");
    }

    /**
     * Checks whether a resolved {@link InetAddress} belongs to a local/private network:
     * loopback, RFC 1918 private IPv4, link-local IPv4/IPv6, or IPv6 ULA ({@code fc00::/7}).
     */
    public static boolean isLocalAddress(InetAddress address) {
        if (address == null) {
            return false;
        }
        if (address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address || bytes.length == 4) {
            return isLocalIpv4Bytes(bytes);
        }
        if (address instanceof Inet6Address || bytes.length == 16) {
            // Unique Local Address (ULA): fc00::/7 (fc00:: - fdff::)
            return (bytes[0] & 0xFE) == 0xFC;
        }
        return false;
    }

    private static boolean isLocalIpv4Bytes(byte[] bytes) {
        if (bytes == null || bytes.length != 4) {
            return false;
        }
        int b0 = bytes[0] & 0xFF;
        int b1 = bytes[1] & 0xFF;

        // 127.0.0.0/8 (loopback)
        if (b0 == 127) {
            return true;
        }
        // 10.0.0.0/8 (RFC 1918)
        if (b0 == 10) {
            return true;
        }
        // 172.16.0.0/12 (RFC 1918: 172.16.0.0 - 172.31.255.255)
        if (b0 == 172 && (b1 & 0xF0) == 16) {
            return true;
        }
        // 192.168.0.0/16 (RFC 1918)
        if (b0 == 192 && b1 == 168) {
            return true;
        }
        // 169.254.0.0/16 (link-local)
        return b0 == 169 && b1 == 254;
    }

    private static byte[] parseIpv4Literal(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        byte[] out = new byte[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) {
                return null;
            }
            int value = 0;
            for (int j = 0; j < part.length(); j++) {
                char c = part.charAt(j);
                if (c < '0' || c > '9') {
                    return null;
                }
                value = value * 10 + (c - '0');
            }
            if (value > 255) {
                return null;
            }
            out[i] = (byte) value;
        }
        return out;
    }
}
