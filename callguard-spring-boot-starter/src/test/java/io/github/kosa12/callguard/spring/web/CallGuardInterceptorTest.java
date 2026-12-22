package io.github.kosa12.callguard.spring.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import io.github.kosa12.callguard.core.context.ThreadLocalContextProvider;
import io.github.kosa12.callguard.core.fingerprint.DefaultFingerprintStrategy;
import io.github.kosa12.callguard.core.fingerprint.FingerprintStrategy;
import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.core.record.StackCapture;

class CallGuardInterceptorTest {

    private final ThreadLocalContextProvider context = new ThreadLocalContextProvider();
    private final FlowRecorder recorder = new FlowRecorder(10);

    private CallGuardInterceptor interceptor(FingerprintStrategy fingerprints) {
        return new CallGuardInterceptor(new HttpCallRecorder(context, recorder, fingerprints, new StackCapture(List.of())));
    }

    private static MockClientHttpRequest request(String url) {
        return new MockClientHttpRequest(HttpMethod.GET, URI.create(url));
    }

    private static final ClientHttpRequestExecution OK = (r, b) -> new MockClientHttpResponse(new byte[0], HttpStatus.OK);

    private FlowSnapshot recorded(String url, ClientHttpRequestExecution execution) throws IOException {
        String id = recorder.open("GET /x", null);
        try (var scope = context.bind(id)) {
            interceptor(new DefaultFingerprintStrategy()).intercept(request(url), new byte[0], execution);
        } catch (IOException expected) {
            // rethrown to the application unchanged
        }
        FlowSnapshot[] out = new FlowSnapshot[1];
        recorder.close(id, flow -> out[0] = flow);
        return out[0];
    }

    @Test
    void portsDefaultByScheme() throws IOException {
        assertThat(recorded("https://h/p", OK).invocations().getFirst().port()).isEqualTo(443);
        assertThat(recorded("http://h/p", OK).invocations().getFirst().port()).isEqualTo(80);
        assertThat(recorded("http://h:81/p", OK).invocations().getFirst().port()).isEqualTo(81);
    }

    @Test
    void transportFailuresAreRecordedAndRethrown() throws IOException {
        FlowSnapshot flow = recorded("http://h/p", (r, b) -> {
            throw new ConnectException("down");
        });
        assertThat(flow.invocations().getFirst().error()).isEqualTo("ConnectException");

        String id = recorder.open("GET /x", null);
        try (var scope = context.bind(id)) {
            assertThatThrownBy(() -> interceptor(new DefaultFingerprintStrategy()).intercept(request("http://h/p"), new byte[0],
                    (r, b) -> {
                        throw new IllegalStateException("boom");
                    })).hasMessage("boom");
        }
    }

    @Test
    void aRecordingFailureNeverAffectsTheCall() throws IOException {
        String id = recorder.open("GET /x", null);
        try (var scope = context.bind(id)) {
            var response = interceptor(r -> {
                throw new IllegalStateException("fingerprint bug");
            }).intercept(request("http://h/p"), new byte[0], OK);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        }
    }

    @Test
    void onlyATestsOwnLoopbackCallsAreTagged() throws Exception {
        CallGuardInterceptor interceptor = interceptor(new DefaultFingerprintStrategy());
        Class<?> currentTest = Class.forName("io.github.kosa12.callguard.spring.test.CurrentTest");
        var start = currentTest.getDeclaredMethod("start", Object.class, String.class);
        var end = currentTest.getDeclaredMethod("end");
        start.setAccessible(true);
        end.setAccessible(true);
        start.invoke(null, null, "T.a");
        try {
            for (String host : List.of("localhost", "127.0.0.1", "[::1]", "example.com")) {
                MockClientHttpRequest request = request("http://" + host + "/p");
                interceptor.intercept(request, new byte[0], OK);
                assertThat(request.getHeaders().containsHeader("X-CallGuard-Test")).isEqualTo(!host.equals("example.com"));
            }
        } finally {
            end.invoke(null);
        }
        MockClientHttpRequest outsideATest = request("http://localhost/p");
        interceptor.intercept(outsideATest, new byte[0], OK);
        assertThat(outsideATest.getHeaders().containsHeader("X-CallGuard-Test")).isFalse();
    }
}
