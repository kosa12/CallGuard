package io.github.kosa12.callguard.core.context;

import java.util.Optional;

/** Binds a flow to the current thread. Not inherited by child threads (explicit propagation is future work). */
public final class ThreadLocalContextProvider implements ExecutionContextProvider {

    private final ThreadLocal<String> current = new ThreadLocal<>();

    @Override
    public Optional<String> currentFlowId() {
        return Optional.ofNullable(current.get());
    }

    /** Restores the previous binding on close, so nested dispatches (forward/error) cannot leak or clobber. */
    public Scope bind(String flowId) {
        String previous = current.get();
        current.set(flowId);
        return () -> {
            if (previous == null) {
                current.remove();
            } else {
                current.set(previous);
            }
        };
    }

    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
