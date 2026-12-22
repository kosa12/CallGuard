package io.github.kosa12.callguard.spring.web;

import io.github.kosa12.callguard.spring.test.CurrentTest;
import io.github.kosa12.callguard.core.context.ExecutionContextProvider;
import io.github.kosa12.callguard.core.fingerprint.FingerprintStrategy;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.RequestDescriptor;
import io.github.kosa12.callguard.core.record.StackCapture;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.util.UriComponentsBuilder;

/** Observes calls made inside a flow. It never alters the request, the response or any exception. */
public final class CallGuardInterceptor implements ClientHttpRequestInterceptor {

    private static final Log log = LogFactory.getLog(CallGuardInterceptor.class);

    private final ExecutionContextProvider context;
    private final FlowRecorder recorder;
    private final FingerprintStrategy fingerprints;
    private final StackCapture stacks;

    public CallGuardInterceptor(ExecutionContextProvider context, FlowRecorder recorder, FingerprintStrategy fingerprints, StackCapture stacks) {
        this.context = context;
        this.recorder = recorder;
        this.fingerprints = fingerprints;
        this.stacks = stacks;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte @NonNull [] body, @NonNull ClientHttpRequestExecution execution) throws IOException {
        Optional<String> flowId = context.currentFlowId();
        if (flowId.isEmpty()) {
            // Outside any business flow. If this is a test calling its own local server, name the test, so that
            // parallel tests can be told apart. Application requests are never touched.
            String test = CurrentTest.headerValue();
            if (test != null && isLoopback(request.getURI().getHost())) {
                request.getHeaders().set(CurrentTest.HEADER, test);
            }
            return execution.execute(request, body);
        }
        Instant start = Instant.now();
        long t0 = System.nanoTime();
        try {
            ClientHttpResponse response = execution.execute(request, body);
            record(flowId.get(), request, body, start, t0, response.getStatusCode().value(), null);
            return response;
        } catch (IOException | RuntimeException e) {
            record(flowId.get(), request, body, start, t0, null, e.getClass().getSimpleName());
            throw e;
        }
    }

    private static boolean isLoopback(String host) {
        return "localhost".equals(host) || "127.0.0.1".equals(host) || "[::1]".equals(host);
    }

    private void record(String flowId, HttpRequest request, byte[] body, Instant start, long t0, Integer status, String error) {
        try {
            URI uri = request.getURI();
            String scheme = uri.getScheme();
            int port = uri.getPort() != -1 ? uri.getPort() : "https".equalsIgnoreCase(scheme) ? 443 : 80;
            Map<String, List<String>> query = new HashMap<>(UriComponentsBuilder.fromUri(uri).build().getQueryParams());
            Map<String, List<String>> headers = new HashMap<>();
            request.getHeaders().forEach(headers::put);
            RequestDescriptor d = new RequestDescriptor(request.getMethod().name(), scheme, uri.getHost(), port,
                    Objects.requireNonNullElse(uri.getRawPath(), ""), query, headers, body);
            recorder.record(new Invocation(UUID.randomUUID().toString(), flowId, d.method(), scheme, d.host(), port, d.path(),
                    d.displayQuery(), fingerprints.fingerprint(d), status, (System.nanoTime() - t0) / 1_000_000, start,
                    stacks.capture(), error));
        } catch (RuntimeException e) {
            log.warn("CallGuard could not record an outgoing request; the call itself was not affected", e);
        }
    }
}
