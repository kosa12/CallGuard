package io.github.kosa12.callguard.spring.web;

import io.github.kosa12.callguard.core.context.ExecutionContextProvider;
import io.github.kosa12.callguard.core.fingerprint.FingerprintStrategy;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.RequestDescriptor;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.core.record.StackCapture;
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
import org.springframework.web.util.UriComponentsBuilder;

/** Turns one outgoing call, from whichever client, into an {@link Invocation} of the current business flow. */
public final class HttpCallRecorder {

    private static final Log log = LogFactory.getLog(HttpCallRecorder.class);

    private final ExecutionContextProvider context;
    private final FlowRecorder recorder;
    private final FingerprintStrategy fingerprints;
    private final StackCapture stacks;

    public HttpCallRecorder(ExecutionContextProvider context, FlowRecorder recorder, FingerprintStrategy fingerprints,
                            StackCapture stacks) {
        this.context = context;
        this.recorder = recorder;
        this.fingerprints = fingerprints;
        this.stacks = stacks;
    }

    /** A call in progress. It may be completed on another thread. */
    @FunctionalInterface
    public interface Call {
        void complete(Integer status, String error);
    }

    /**
     * Starts recording on the calling thread, where the flow and the application stack are.
     *
     * @return null if this thread is not handling a business flow, or recording is impossible
     */
    public Call begin(String method, URI uri, Map<String, List<String>> headers, byte[] body) {
        Optional<String> flowId = context.currentFlowId();
        if (flowId.isEmpty()) {
            return null;
        }
        try {
            String scheme = uri.getScheme();
            int port = uri.getPort() != -1 ? uri.getPort() : "https".equalsIgnoreCase(scheme) ? 443 : 80;
            Map<String, List<String>> query = new HashMap<>(UriComponentsBuilder.fromUri(uri).build().getQueryParams());
            RequestDescriptor d = new RequestDescriptor(method, scheme, uri.getHost(), port,
                    Objects.requireNonNullElse(uri.getRawPath(), ""), query, headers, body);
            String fingerprint = fingerprints.fingerprint(d);
            List<Frame> stack = stacks.capture();
            Instant start = Instant.now();
            long t0 = System.nanoTime();
            return (status, error) -> recorder.record(new Invocation(UUID.randomUUID().toString(), flowId.get(), method,
                    scheme, d.host(), port, d.path(), d.displayQuery(), fingerprint, status,
                    (System.nanoTime() - t0) / 1_000_000, start, stack, error));
        } catch (RuntimeException e) {
            log.warn("CallGuard could not record an outgoing request; the call itself was not affected", e);
            return null;
        }
    }
}
