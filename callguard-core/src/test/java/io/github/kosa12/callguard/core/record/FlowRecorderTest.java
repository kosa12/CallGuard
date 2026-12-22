package io.github.kosa12.callguard.core.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class FlowRecorderTest {

    private final FlowRecorder recorder = new FlowRecorder(10);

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
