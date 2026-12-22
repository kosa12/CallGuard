package io.github.kosa12.callguard.core.detection;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.List;

/** A rule inspects one finished flow. Add new rules by implementing this; the engine never changes. */
public interface DetectionRule {
    List<Violation> evaluate(FlowSnapshot flow);
}
