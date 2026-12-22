package io.github.kosa12.callguard.core.model;

import java.util.List;

/** Immutable view of a finished business flow. {@code testName} may be null when it cannot be determined. */
public record FlowSnapshot(String id, String entryPoint, String testName, List<Invocation> invocations, int dropped) {
}
