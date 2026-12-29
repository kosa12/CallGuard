package io.github.kosa12.callguard.spring.web;

import io.github.kosa12.callguard.spring.agent.ClientInstrumentation;
import io.github.kosa12.callguard.spring.agent.Layers;
import io.github.kosa12.callguard.spring.test.CurrentTest;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/** Observes calls made inside a flow. It never alters the request, the response or any exception. */
public final class CallGuardInterceptor implements ClientHttpRequestInterceptor {

    private final HttpCallRecorder calls;

    public CallGuardInterceptor(HttpCallRecorder calls) {
        this.calls = calls;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
        Map<String, List<String>> headers = new HashMap<>();
        request.getHeaders().forEach(headers::put);
        HttpCallRecorder.Call call = calls.begin(request.getMethod().name(), request.getURI(), headers, body);
        if (call == null) {
            // Outside any business flow. If this is a test calling its own local server, name the test, so that
            // parallel tests can be told apart. Application requests are never touched.
            String test = CurrentTest.headerValue();
            if (test != null && isLoopback(request.getURI().getHost())) {
                request.getHeaders().set(CurrentTest.HEADER, test);
            }
            return execution.execute(request, body);
        }
        int sentBefore = Layers.sent();
        Layers.push(); // the HTTP library underneath must not record this call again
        try {
            ClientHttpResponse response = execution.execute(request, body);
            // an interceptor after this one may have answered from a cache; without the agent there is no telling
            if (Layers.sent() != sentBefore || !ClientInstrumentation.watches(calls)) {
                call.complete(response.getStatusCode().value(), null);
            }
            return response;
        } catch (IOException | RuntimeException e) {
            call.complete(null, e.getClass().getSimpleName());
            throw e;
        } finally {
            Layers.pop();
        }
    }

    private static boolean isLoopback(String host) {
        return "localhost".equals(host) || "127.0.0.1".equals(host) || "[::1]".equals(host);
    }
}
