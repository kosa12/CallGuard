package io.github.kosa12.callguard.core.model;

import java.util.List;

/**
 * Immutable view of a finished business flow. {@code testName} may be null when it cannot be determined, and
 * {@code route} (such as {@code GET /users/{name}}) when the web framework matched none.
 */
public record FlowSnapshot(String id, String entryPoint, String testName, List<Invocation> invocations, int dropped,
                           String route) {

    public FlowSnapshot(String id, String entryPoint, String testName, List<Invocation> invocations, int dropped) {
        this(id, entryPoint, testName, invocations, dropped, null);
    }
}
