package io.github.kosa12.callguard.core.fingerprint;

import io.github.kosa12.callguard.core.model.RequestDescriptor;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;

/**
 * Fingerprint = SHA-256 over method, scheme, host, port, path, sorted query, the configured identity/representation
 * headers and the body. Headers are only ever hashed, never stored, so auth and tenant values stay out of reports.
 */
public final class DefaultFingerprintStrategy implements FingerprintStrategy {

    /** Headers that change the meaning of a response. Tracing/correlation headers are deliberately absent. */
    public static final Set<String> DEFAULT_HEADERS =
            Set.of("authorization", "cookie", "accept", "accept-language", "x-tenant-id", "tenant-id", "x-tenant");

    private final Set<String> headers;
    private final Set<String> ignoredQueryParams;

    public DefaultFingerprintStrategy(Set<String> headers, Set<String> ignoredQueryParams) {
        this.headers = lower(headers);
        this.ignoredQueryParams = lower(ignoredQueryParams);
    }

    public DefaultFingerprintStrategy() {
        this(DEFAULT_HEADERS, Set.of());
    }

    @Override
    public String fingerprint(RequestDescriptor r) {
        StringBuilder sb = new StringBuilder();
        sb.append(r.method().toUpperCase(Locale.ROOT)).append('|').append(r.scheme().toLowerCase(Locale.ROOT)).append('|')
                .append(r.host().toLowerCase(Locale.ROOT)).append('|').append(r.port()).append('|').append(r.path()).append('|');
        new TreeMap<>(r.query()).forEach((k, vs) -> {
            if (!ignoredQueryParams.contains(k.toLowerCase(Locale.ROOT))) {
                vs.stream().sorted().forEach(v -> sb.append(k).append('=').append(v).append('&'));
            }
        });
        sb.append('|');
        TreeMap<String, List<String>> selected = new TreeMap<>();
        r.headers().forEach((k, v) -> {
            if (headers.contains(k.toLowerCase(Locale.ROOT))) {
                selected.put(k.toLowerCase(Locale.ROOT), v);
            }
        });
        selected.forEach((k, v) -> sb.append(k).append('=').append(v).append(';'));
        sb.append('|').append(r.body() == null ? "" : sha256(r.body()));
        return sha256(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static Set<String> lower(Set<String> in) {
        return in.stream().map(s -> s.toLowerCase(Locale.ROOT)).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static String sha256(byte[] bytes) {
        return hash("SHA-256", bytes);
    }

    static String hash(String algorithm, byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // cannot happen for SHA-256: every JVM has it
        }
    }
}
