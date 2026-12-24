package com.mannfood.app;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.Locale;

/**
 * Conservative validation for iframe URLs discovered inside the public share
 * wrapper. The APK must never navigate its main frame to an internal or
 * placeholder host (for example space.hatch.invalid); when validation is not
 * conclusive it stays on the public share URL instead.
 */
final class FrameUrlValidator {
    private FrameUrlValidator() {}

    static boolean isPublicHttpsUrl(String value) {
        if (value == null || value.trim().isEmpty()) return false;
        try {
            URI uri = new URI(value.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            if (uri.getUserInfo() != null) return false;
            int port = uri.getPort();
            if (port != -1 && port != 443) return false;

            String host = uri.getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.US);
            if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
            if (host.isEmpty() || host.length() > 253) return false;
            if (host.equals("localhost") || host.endsWith(".localhost")) return false;
            if (host.equals("muse.ai") || host.endsWith(".muse.ai")) return false;
            if (host.contains("recaptcha") || host.equals("google.com")
                    || host.endsWith(".google.com")) return false;

            // Only DNS names are accepted. IP literals (public or private)
            // are not a confirmed public app origin for this wrapper.
            if (isIpLiteral(host)) return false;
            if (!host.contains(".")) return false;

            String[] labels = host.split("\\.");
            if (labels.length < 2) return false;
            for (String label : labels) {
                if (label.isEmpty() || label.length() > 63) return false;
                if (label.startsWith("-") || label.endsWith("-")) return false;
                for (int i = 0; i < label.length(); i++) {
                    char c = label.charAt(i);
                    boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-';
                    if (!ok) return false;
                }
            }

            String tld = labels[labels.length - 1];
            if (tld.length() < 2) return false;
            for (int i = 0; i < tld.length(); i++) {
                char c = tld.charAt(i);
                if (c < 'a' || c > 'z') return false;
            }
            return !isReservedSuffix(tld) && !isReservedHost(host);
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isPublicAddress(InetAddress address) {
        if (address == null) return false;
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address && bytes.length == 4) {
            int a = bytes[0] & 0xff;
            int b = bytes[1] & 0xff;
            int c = bytes[2] & 0xff;
            if (a == 0 || a == 10 || a == 127 || a >= 240) return false;
            if (a == 100 && b >= 64 && b <= 127) return false; // CGNAT
            if (a == 169 && b == 254) return false; // link-local
            if (a == 172 && b >= 16 && b <= 31) return false; // private
            if (a == 192 && b == 0 && (c == 0 || c == 2)) return false; // IETF/doc
            if (a == 192 && b == 88 && c == 99) return false; // deprecated relay
            if (a == 192 && b == 168) return false; // private
            if (a == 198 && (b == 18 || b == 19)) return false; // benchmarking
            if (a == 198 && b == 51 && c == 100) return false; // documentation
            if (a == 203 && b == 0 && c == 113) return false; // documentation
            return true;
        }
        if (address instanceof Inet6Address && bytes.length == 16) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            if ((first & 0xfe) == 0xfc) return false; // unique-local fc00::/7
            if (first == 0xfe && (second & 0xc0) == 0x80) return false; // link-local
            if (first == 0xff) return false; // multicast
            if (first == 0x20 && second == 0x01 && (bytes[2] & 0xff) == 0x0d
                    && (bytes[3] & 0xff) == 0xb8) return false; // documentation
            // Accept only global unicast 2000::/3.
            return (first & 0xe0) == 0x20;
        }
        return false;
    }

    private static boolean isReservedSuffix(String tld) {
        return tld.equals("invalid") || tld.equals("local") || tld.equals("internal")
                || tld.equals("intranet") || tld.equals("corp") || tld.equals("home")
                || tld.equals("lan") || tld.equals("onion") || tld.equals("test")
                || tld.equals("example") || tld.equals("localhost") || tld.equals("alt")
                || tld.equals("arpa");
    }

    private static boolean isReservedHost(String host) {
        return host.equals("example.com") || host.endsWith(".example.com")
                || host.equals("example.net") || host.endsWith(".example.net")
                || host.equals("example.org") || host.endsWith(".example.org");
    }

    private static boolean isIpLiteral(String host) {
        if (host.startsWith("[") || host.contains(":")) return true;
        String[] parts = host.split("\\.");
        if (parts.length != 4) return false;
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3) return false;
            for (int i = 0; i < part.length(); i++) {
                if (!Character.isDigit(part.charAt(i))) return false;
            }
            try {
                if (Integer.parseInt(part) > 255) return false;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }
}
