package io.github.kosa12.callguard.core.fingerprint;

import io.github.kosa12.callguard.core.model.RequestDescriptor;

/** Decides when two requests are "the same". Implementations must not leak sensitive values. */
public interface FingerprintStrategy {
    String fingerprint(RequestDescriptor request);
}
