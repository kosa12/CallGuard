package io.github.kosamatyas.callguard.core;

import java.util.List;

public final class DetectionEngine {
    private final List<DetectionRule> rules;

    public DetectionEngine(List<DetectionRule> rules) {
        this.rules = List.copyOf(rules);
    }

    public List<Violation> analyze(FlowSnapshot flow) {
        return rules.stream().flatMap(r -> r.evaluate(flow).stream()).toList();
    }
}
