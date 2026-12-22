package io.github.kosa12.callguard.core.context;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

class ThreadLocalContextProviderTest {

    @Test
    void nestedBindingsRestoreThePreviousFlow() {
        ThreadLocalContextProvider context = new ThreadLocalContextProvider();
        try (var outer = context.bind("a")) {
            try (var inner = context.bind("b")) {
                assertThat(context.currentFlowId()).contains("b");
            }
            assertThat(context.currentFlowId()).contains("a");
        }
        assertThat(context.currentFlowId()).isEmpty();
    }
}
