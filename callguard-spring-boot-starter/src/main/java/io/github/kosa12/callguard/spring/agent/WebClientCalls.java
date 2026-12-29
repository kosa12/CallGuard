package io.github.kosa12.callguard.spring.agent;

import io.github.kosa12.callguard.spring.web.HttpCallRecorder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import reactor.core.publisher.Mono;

/**
 * {@code WebClient} sends when subscribed, not when called, so the call is recorded per subscription: against the flow
 * of the subscribing thread. {@code block()} and {@code zip} subscribe on the caller's thread; a call chained with
 * {@code flatMap} is subscribed on a network thread, which has no flow.
 */
final class WebClientCalls {

    private static final Log log = LogFactory.getLog(WebClientCalls.class);

    private WebClientCalls() {
    }

    /** Signals, values and errors pass through unchanged. */
    static Mono<ClientResponse> observe(List<HttpCallRecorder> recorders, ClientRequest request, Mono<ClientResponse> response) {
        // fromDirect, not from: from() cancels after the first item, which closes a Netty response before its body is read
        return Mono.fromDirect(subscriber -> {
            HttpCallRecorder.Call call = Layers.nested() ? null : begin(recorders, request);
            Mono<ClientResponse> observed = call == null ? response : completing(response, call);
            Layers.push(); // a JDK connector underneath sends during this subscription; it must not record again
            try {
                observed.subscribe(subscriber);
            } finally {
                Layers.pop();
            }
        });
    }

    private static HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, ClientRequest request) {
        try {
            Map<String, List<String>> headers = new HashMap<>();
            request.headers().forEach(headers::put);
            List<String> cookies = new ArrayList<>(); // kept apart from the headers until the request is written
            request.cookies().forEach((name, values) -> values.forEach(v -> cookies.add(name + "=" + v)));
            if (!cookies.isEmpty()) {
                headers.put(HttpHeaders.COOKIE, cookies);
            }
            return ClientAdapter.begin(recorders, request.method().name(), request.url(), headers,
                    request.body() != BodyInserters.empty()); // a shared instance, and the default
        } catch (RuntimeException e) {
            log.warn("CallGuard could not read an outgoing request; the call itself was not affected", e);
            return null;
        }
    }

    private static Mono<ClientResponse> completing(Mono<ClientResponse> response, HttpCallRecorder.Call call) {
        AtomicBoolean done = new AtomicBoolean();
        return response
                .doOnNext(r -> complete(done, call, r, null))
                .doOnError(e -> complete(done, call, null, e.getClass().getSimpleName()))
                .doOnCancel(() -> complete(done, call, null, "Cancelled")); // e.g. a timeout
    }

    /** Runs inside the application's pipeline, so nothing may escape. */
    static void complete(AtomicBoolean done, HttpCallRecorder.Call call, ClientResponse response, String error) {
        if (done.compareAndSet(false, true)) {
            try {
                call.complete(response == null ? null : response.statusCode().value(), error);
            } catch (RuntimeException e) {
                log.warn("CallGuard could not record a response; the call itself was not affected", e);
            }
        }
    }
}
