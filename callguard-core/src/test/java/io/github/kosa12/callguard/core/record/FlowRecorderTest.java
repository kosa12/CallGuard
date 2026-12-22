package io.github.kosa12.callguard.core.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.kosa12.callguard.core.model.Invocation;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class FlowRecorderTest {

    private final FlowRecorder recorder = new FlowRecorder(10);

    @Test
    void unknownFlowsAreIgnoredAndTheCapIsCounted() {
        FlowRecorder small = new FlowRecorder(1);
        String id = small.open("GET /x", null);
        Invocation call = new Invocation("i", id, "GET", "http", "h", 80, "/p", "", "fp", 200, 1, Instant.EPOCH, List.of(), null);
        small.record(call);
        small.record(call);
        small.close(id, flow -> assertThat(flow.dropped()).isEqualTo(1));
        small.record(call); // late call after close
        small.close("nope", flow -> {
            throw new AssertionError("must not run");
        });
        assertThat(small.openFlows()).isZero();
    }

    @Test
    void openFlowsCanBeLimitedToOneTest() {
        recorder.open("a", "T.a");
        recorder.open("b", "T.b");
        recorder.open("c", null);
        assertThat(recorder.openFlows("T.a")).isEqualTo(2);
    }

    @Test
    void flowStaysOpenUntilItsAnalysisHasFinished() {
        String id = recorder.open("GET /x", "T.a");
        recorder.close(id, flow -> assertThat(recorder.openFlows("T.a")).isEqualTo(1));
        assertThat(recorder.openFlows()).isZero();
    }

    @Test
    void failingAnalysisStillDiscardsTheFlow() {
        String id = recorder.open("GET /x", null);
        assertThatThrownBy(() -> recorder.close(id, flow -> {
            throw new IllegalStateException();
        })).isInstanceOf(IllegalStateException.class);
        assertThat(recorder.openFlows()).isZero();
    }
}
