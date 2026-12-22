package io.github.kosamatyas.callguard.core;

import java.util.List;

public interface Reporter {
    void report(FlowSnapshot flow, List<Violation> violations);
}
