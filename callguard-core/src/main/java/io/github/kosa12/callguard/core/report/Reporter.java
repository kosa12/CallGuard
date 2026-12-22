package io.github.kosa12.callguard.core.report;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.List;

public interface Reporter {
    void report(FlowSnapshot flow, List<Violation> violations);
}
