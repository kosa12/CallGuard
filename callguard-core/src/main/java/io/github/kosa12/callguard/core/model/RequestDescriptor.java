package io.github.kosa12.callguard.core.model;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Client-independent view of an outgoing request; the only thing fingerprinting needs. */
public record RequestDescriptor(String method, String scheme, String host, int port, String path,
                                Map<String, List<String>> query, Map<String, List<String>> headers, byte[] body) {

    /** Query string for display; values of obviously secret parameters are masked. */
    public String displayQuery() {
        if (query.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        new TreeMap<>(query).forEach((k, vs) -> vs.forEach(v -> {
            sb.append(sb.isEmpty() ? '?' : '&').append(k).append('=')
                    .append(k.toLowerCase(Locale.ROOT).matches(".*(token|secret|passw|pwd|key|auth|sig|jwt|credential).*") ? "***" : v);
        }));
        return sb.toString();
    }
}
