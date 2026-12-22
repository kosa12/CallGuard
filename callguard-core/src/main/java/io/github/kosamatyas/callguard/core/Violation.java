package io.github.kosamatyas.callguard.core;

import java.util.List;

public record Violation(String rule, String title, FlowSnapshot flow, String request, List<Invocation> invocations,
                        int redundantCalls, long redundantDurationMs, Confidence confidence, String recommendation) {

    public enum Confidence { HIGH, MEDIUM, LOW }
}
