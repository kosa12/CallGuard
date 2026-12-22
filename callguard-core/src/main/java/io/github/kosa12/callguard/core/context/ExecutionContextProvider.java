package io.github.kosa12.callguard.core.context;

import java.util.Optional;

/** Answers "which flow is the calling code part of?". Async/virtual-thread/reactive providers can replace the default. */
public interface ExecutionContextProvider {
    Optional<String> currentFlowId();
}
