package io.github.kosa12.callguard.core.detection;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Violation;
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
