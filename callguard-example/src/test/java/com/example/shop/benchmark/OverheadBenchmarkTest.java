package com.example.shop.benchmark;

import io.github.kosa12.callguard.core.fingerprint.DefaultFingerprintStrategy;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.core.record.StackCapture;
import io.github.kosa12.callguard.core.context.ThreadLocalContextProvider;
import io.github.kosa12.callguard.spring.web.CallGuardInterceptor;
import io.github.kosa12.callguard.spring.web.HttpCallRecorder;
import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

/**
 * Cost the interceptor adds to one outgoing call (the network is a no-op). Run with:
 * {@code mvn verify -Dcallguard.benchmark=true}
 */
@EnabledIfSystemProperty(named = "callguard.benchmark", matches = "true")
class OverheadBenchmarkTest {

    private static final int CALLS = 20_000;
    private static final int ROUNDS = 7;
    private static final int STACK_DEPTH = 80; // roughly a servlet request inside Tomcat

    private final ThreadLocalContextProvider context = new ThreadLocalContextProvider();
    private final FlowRecorder recorder = new FlowRecorder(1000);
    private final CallGuardInterceptor interceptor = new CallGuardInterceptor(new HttpCallRecorder(context, recorder,
            new DefaultFingerprintStrategy(), new StackCapture(List.of("com.example"))));
    private final MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET, URI.create("http://customer/customers/42?x=1"));
    private final ClientHttpRequestExecution noNetwork = (r, b) -> new MockClientHttpResponse(new byte[0], HttpStatus.OK);

    @Test
    void measure() throws IOException {
        round(false);
        round(true); // warm-up
        System.out.printf("CallGuard overhead per outgoing call (median of %d rounds x %d calls, stack depth %d):%n", ROUNDS, CALLS, STACK_DEPTH);
        System.out.printf("  outside a flow: %.2f us%n", median(false));
        System.out.printf("  recording:      %.2f us%n", median(true));
    }

    private double median(boolean recording) throws IOException {
        double[] us = new double[ROUNDS];
        for (int i = 0; i < ROUNDS; i++) {
            us[i] = round(recording);
        }
        Arrays.sort(us);
        return us[ROUNDS / 2];
    }

    private double round(boolean recording) throws IOException {
        long start = System.nanoTime();
        for (int i = 0; i < CALLS; i += 100) { // a fresh flow every 100 calls, well under the per-flow cap
            if (recording) {
                String id = recorder.open("GET /bench", null);
                try (var scope = context.bind(id)) {
                    batch(STACK_DEPTH);
                }
                recorder.close(id, flow -> { });
            } else {
                batch(STACK_DEPTH);
            }
        }
        return (System.nanoTime() - start) / 1000.0 / CALLS;
    }

    private void batch(int depth) throws IOException {
        if (depth > 0) {
            batch(depth - 1);
            return;
        }
        for (int i = 0; i < 100; i++) {
            interceptor.intercept(request, new byte[0], noNetwork).close();
        }
    }
}
