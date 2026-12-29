package io.github.kosa12.callguard.spring.agent;

import io.github.kosa12.callguard.spring.web.HttpCallRecorder;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import reactor.core.publisher.Mono;

/**
 * Receives what the rewritten clients report. The rewriting is JVM-wide, so every application context registers its
 * recorder here; only the one handling the current thread's request has a flow and records.
 */
final class HookHandler {

    static final List<HttpCallRecorder> RECORDERS = new CopyOnWriteArrayList<>();

    private static final Log log = LogFactory.getLog(HookHandler.class);

    private HookHandler() {
    }

    /** What {@link #enter} remembers for {@link #exit}; {@code call} is null if this layer records nothing. */
    private record Token(ClientAdapter adapter, HttpCallRecorder.Call call) {
    }

    static Object enter(Object client, Object[] arguments) {
        if (!ClientAdapter.runsInterceptors(client)) {
            Layers.countSent();
        }
        ClientAdapter adapter = ClientAdapter.of(client);
        if (adapter == null) {
            return null;
        }
        HttpCallRecorder.Call call = null;
        if (!Layers.nested()) {
            try {
                call = adapter.begin(RECORDERS, client, arguments);
            } catch (Exception e) {
                log.warn("CallGuard could not read an outgoing request; the call itself was not affected", e);
            }
        }
        Layers.push();
        return new Token(adapter, call);
    }

    @SuppressWarnings("unchecked")
    static Object observe(Object request, Object publisher) {
        try {
            return WebClientCalls.observe(RECORDERS, (ClientRequest) request, (Mono<ClientResponse>) publisher);
        } catch (RuntimeException | LinkageError e) {
            log.warn("CallGuard could not watch a WebClient request; the call itself was not affected", e);
            return publisher;
        }
    }

    static void exit(Object[] outcome) {
        Token token = (Token) outcome[0];
        Layers.pop();
        if (token.call() == null) {
            return;
        }
        if (outcome[2] instanceof Throwable failure) {
            token.call().complete(null, failure.getClass().getSimpleName());
        } else if (outcome[1] instanceof CompletionStage<?> pending) {
            // only observes: the application keeps its own future, unchanged
            pending.whenComplete((response, failure) -> {
                if (failure != null) {
                    Throwable cause = failure instanceof CompletionException ? failure.getCause() : failure;
                    token.call().complete(null, cause.getClass().getSimpleName());
                } else {
                    complete(token, response);
                }
            });
        } else {
            complete(token, outcome[1]);
        }
    }

    private static void complete(Token token, Object response) {
        try {
            token.call().complete(token.adapter().status(response), null);
        } catch (Exception e) {
            log.warn("CallGuard could not read a response; the call itself was not affected", e);
        }
    }
}
