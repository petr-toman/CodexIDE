package org.codexide.codex;

import java.net.URI;
import java.util.Locale;
import java.util.Map;

/** Process-local proxy configuration; does not change the JVM or operating system. */
public final class ProxyEnvironment {
    public static final String DEFAULT_BYPASS = "localhost,127.0.0.1,::1";
    private ProxyEnvironment() { }

    public static void validate(final String url, final String bypass) {
        try {
            final URI uri = URI.create(url.trim());
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getRawUserInfo() != null
                    || uri.getPort() == 0 || uri.getPort() > 65535
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !(uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath()))) {
                throw new IllegalArgumentException();
            }
        } catch (final RuntimeException ex) {
            throw new IllegalArgumentException("Enter an HTTP or HTTPS proxy URL (host and optional port, no credentials).");
        }
        if (bypass == null || bypass.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Enter a comma-separated proxy bypass list without control characters.");
        }
    }

    /** Replace all inherited proxy variants, leaving unrelated environment entries intact. */
    static void apply(final Map<String, String> env, final String url, final String bypass) {
        validate(url, bypass);
        env.keySet().removeIf(key -> switch (key.toLowerCase(Locale.ROOT)) {
            case "http_proxy", "https_proxy", "all_proxy", "no_proxy" -> true;
            default -> false;
        });
        for (final String key : new String[] {"HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY"}) {
            env.put(key, url.trim());
            env.put(key.toLowerCase(Locale.ROOT), url.trim());
        }
        env.put("NO_PROXY", bypass.trim());
        env.put("no_proxy", bypass.trim());
    }
}
