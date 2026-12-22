package io.github.kosamatyas.callguard.core;

/** Decides when two requests are "the same". Implementations must not leak sensitive values. */
public interface FingerprintStrategy {
    String fingerprint(RequestDescriptor request);
}
