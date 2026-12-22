package io.github.kosa12.callguard.core.model;

import java.time.Instant;
import java.util.List;

/**
 * One recorded outgoing HTTP call. Holds no headers, cookies or payloads: only the fingerprint hash of them.
 * {@code stack} is outermost-first (controller ... client).
 */
public record Invocation(String id, String flowId, String method, String scheme, String host, int port, String path,
                         String query, String fingerprint, Integer status, long durationMs, Instant start,
                         List<Frame> stack, String error) {

    public boolean failed() {
        return error != null || status == null || status >= 400;
    }

    public String authority() {
        return host + ":" + port;
    }

    public String url() {
        return scheme + "://" + host + ("http".equals(scheme) && port == 80 || "https".equals(scheme) && port == 443 ? "" : ":" + port)
                + path + query;
    }
}
