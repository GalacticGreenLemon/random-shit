package dev.kinetic.pack;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * The address a player used to reach the server, read from the handshake.
 *
 * <p>Since 26.x the handshake host can carry extra properties after a
 * {@code ?}, e.g. {@code localhost?_o=127.0.0.1%3A25565}, where {@code _o} is
 * the address the player originally typed (sent when it differs from the
 * resolved host, as after an SRV redirect or a reverse lookup). Paper's
 * virtual host returns that string unparsed.
 */
record JoinAddress(String host, int port) {
    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");

    /**
     * @param raw  the handshake host string
     * @param port the handshake port (the port the client connected to)
     */
    static JoinAddress parse(String raw, int port) {
        if (raw == null) return null;
        String host = raw;
        int nul = host.indexOf('\0'); // legacy modloader markers
        if (nul >= 0) host = host.substring(0, nul);
        String origin = null;
        int q = host.indexOf('?');
        if (q >= 0) {
            for (String pair : host.substring(q + 1).split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && decode(pair.substring(0, eq)).equals("_o")) origin = decode(pair.substring(eq + 1));
            }
            host = host.substring(0, q);
        }
        host = clean(host);

        // Prefer what the player typed when it pins down an exact address:
        // an IP literal (the resolved name may only be a reverse-DNS name) or
        // an explicit host:port. A bare hostname may have been an SRV record,
        // whose real target is the resolved host and port instead.
        if (origin != null && !origin.isBlank()) {
            JoinAddress typed = splitHostPort(origin.trim(), -1);
            if (typed != null && (typed.port > 0 || isIpLiteral(typed.host))) {
                return new JoinAddress(typed.host, typed.port > 0 ? typed.port : port);
            }
        }
        return host.isEmpty() ? null : new JoinAddress(host, port);
    }

    /** "host", "host:port", "[v6]" or "[v6]:port"; a bare IPv6 address has no port. */
    static JoinAddress splitHostPort(String addr, int defaultPort) {
        if (addr.isEmpty()) return null;
        if (addr.startsWith("[")) {
            int close = addr.indexOf(']');
            if (close < 0) return null;
            String host = addr.substring(1, close);
            int port = defaultPort;
            if (addr.length() > close + 2 && addr.charAt(close + 1) == ':') port = parsePort(addr.substring(close + 2), defaultPort);
            return new JoinAddress(host, port);
        }
        int first = addr.indexOf(':');
        int last = addr.lastIndexOf(':');
        if (first >= 0 && first == last) {
            return new JoinAddress(clean(addr.substring(0, first)), parsePort(addr.substring(first + 1), defaultPort));
        }
        return new JoinAddress(clean(addr), defaultPort);
    }

    private static int parsePort(String s, int fallback) {
        try {
            int p = Integer.parseInt(s.trim());
            return p > 0 && p < 65536 ? p : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String clean(String host) {
        host = host.trim();
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1); // FQDN form from SRV records
        return host;
    }

    static boolean isIpLiteral(String host) {
        return IPV4.matcher(host).matches() || host.contains(":");
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return s;
        }
    }

    /** host:port for a URL, bracketing IPv6. */
    String authority() {
        String h = host.contains(":") ? "[" + host + "]" : host;
        return h + ":" + port;
    }
}
