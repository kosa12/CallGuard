package io.github.kosa12.callguard.spring.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.test.context.TestContext;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.spring.CallGuardProperties;
import io.github.kosa12.callguard.spring.report.ReportCollector;

@ExtendWith(OutputCaptureExtension.class)
class CallGuardTestListenerTest {

    private final CallGuardTestListener listener = new CallGuardTestListener();
    private final CallGuardProperties properties = new CallGuardProperties();
    private final FlowRecorder recorder = new FlowRecorder(10);

    public void sample() {
    }

    private TestContext context(Map<Class<?>, Object> beans, Throwable failure, boolean loaded) throws Exception {
        TestContext context = mock(TestContext.class);
        doReturn(CallGuardTestListenerTest.class).when(context).getTestClass();
        when(context.getTestMethod()).thenReturn(CallGuardTestListenerTest.class.getMethod("sample"));
        when(context.getTestException()).thenReturn(failure);
        when(context.hasApplicationContext()).thenReturn(loaded);
        StaticApplicationContext application = new StaticApplicationContext();
        beans.forEach((type, bean) -> application.getBeanFactory().registerSingleton(type.getName(), bean));
        when(context.getApplicationContext()).thenReturn(application);
        return context;
    }

    private void run(TestContext context) {
        listener.beforeTestMethod(context);
        listener.afterTestMethod(context);
    }

    @Test
    void doesNothingUnlessThereIsSomethingToJudge() throws Exception {
        properties.setMode(CallGuardProperties.Mode.FAIL);
        assertThatCode(() -> {
            run(context(Map.of(), null, false));
            run(context(Map.of(), new AssertionError("the test failed by itself"), true));
            run(context(Map.of(), null, true));
            run(context(Map.of(CallGuardProperties.class, properties), null, true));
            run(context(Map.of(CallGuardProperties.class, properties, FlowRecorder.class, recorder), null, true));
        }).doesNotThrowAnyException();
    }

    @Test
    void waitingForAStuckFlowGivesUpSayingSoAndHonoursInterruption(CapturedOutput output) throws Exception {
        properties.setMode(CallGuardProperties.Mode.FAIL);
        TestContext context = context(Map.of(CallGuardProperties.class, properties, FlowRecorder.class, recorder,
                ReportCollector.class, new ReportCollector()), null, true);
        recorder.open("GET /never-finishes", null);

        long start = System.nanoTime();
        run(context);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofSeconds(4));
        assertThat(output).containsOnlyOnce("stopped waiting for requests still being handled after CallGuardTestListenerTest.sample");

        Thread.currentThread().interrupt();
        run(context);
        assertThat(Thread.interrupted()).isTrue();
    }
}
