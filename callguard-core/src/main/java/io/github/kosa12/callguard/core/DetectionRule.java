package io.github.kosa12.callguard.core;

import java.util.List;

/** A rule inspects one finished flow. Add new rules by implementing this; the engine never changes. */
public interface DetectionRule {
    List<Violation> evaluate(FlowSnapshot flow);
}
