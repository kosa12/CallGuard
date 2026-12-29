package io.github.kosa12.callguard.spring.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpServer;
import io.github.kosa12.callguard.core.context.ThreadLocalContextProvider;
import io.github.kosa12.callguard.core.fingerprint.DefaultFingerprintStrategy;
import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.core.record.StackCapture;
import io.github.kosa12.callguard.spring.web.CallGuardInterceptor;
import io.github.kosa12.callguard.spring.web.HttpCallRecorder;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.message.BasicClassicHttpRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.http.HttpMethod;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import reactor.core.publisher.Mono;

/** Real calls through the rewritten clients, including the ways they can fail. */
class ClientInstrumentationTest {

    private static final FlowRecorder FLOWS = new FlowRecorder(100);
    private static final ThreadLocalContextProvider CONTEXT = new ThreadLocalContextProvider();
    private static final HttpCallRecorder CALLS =
            new HttpCallRecorder(CONTEXT, FLOWS, new DefaultFingerprintStrategy(), new StackCapture(List.of()));
    private static HttpServer server;
    private static ClientInstrumentation instrumentation;
    private static String url;
    private static String deadUrl;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        url = "http://localhost:" + server.getAddress().getPort();
        try (ServerSocket unused = new ServerSocket(0)) {
            deadUrl = "http://localhost:" + unused.getLocalPort(); // closed again: connections are refused
        }
        instrumentation = ClientInstrumentation.start(CALLS);
    }

    @AfterAll
    static void stop() {
        instrumentation.close();
        server.stop(0);
    }

    private interface Action {
        void run() throws Exception;
    }

    private static List<Invocation> recorded(Action action) {
        String id = FLOWS.open("GET /x", null);
        try (var scope = CONTEXT.bind(id)) {
            action.run();
        } catch (Exception expected) {
            // the application's own exception, passed through untouched
        }
        FlowSnapshot[] out = new FlowSnapshot[1];
        await().untilAsserted(() -> assertThat(Layers.nested()).isFalse());
        FLOWS.close(id, flow -> out[0] = flow);
        return out[0].invocations();
    }

    private static HttpRequest get(String target) {
        return HttpRequest.newBuilder(URI.create(target)).build();
    }

    @Test
    void refusedConnectionsAreRecordedAsFailuresForEveryClient() {
        assertThat(recorded(() -> HttpClient.newHttpClient().send(get(deadUrl), HttpResponse.BodyHandlers.discarding())))
                .singleElement().extracting(Invocation::error).isEqualTo("ConnectException");
        assertThat(recorded(() -> RestClient.create().get().uri(deadUrl).retrieve().toBodilessEntity()))
                .singleElement().matches(Invocation::failed);
        assertThat(recorded(() -> {
            try (CloseableHttpClient client = HttpClients.custom().disableAutomaticRetries().build()) {
                client.execute(new HttpGet(deadUrl), response -> null);
            }
        })).singleElement().extracting(Invocation::error).isEqualTo("HttpHostConnectException");
    }

    @Test
    void anAsynchronousFailureIsRecordedWithItsCause() {
        List<Invocation> calls = recorded(() -> {
            var pending = HttpClient.newHttpClient().sendAsync(get(deadUrl), HttpResponse.BodyHandlers.discarding());
            assertThatThrownBy(pending::join).hasCauseInstanceOf(java.net.ConnectException.class);
            Thread.sleep(200); // the observer runs on the client's thread
        });
        assertThat(calls).singleElement().extracting(Invocation::error).isEqualTo("ConnectException");
    }

    @Test
    void anUnreadableRequestIsStillSentAndNothingBreaks() {
        assertThat(recorded(() -> {
            try (CloseableHttpClient client = HttpClients.createDefault()) {
                client.execute(HttpHost.create(URI.create(url)), new BasicClassicHttpRequest("GET", "/a b"), response -> null);
            }
        })).isEmpty();
    }

    @Test
    void aMinimalApacheClientGivenHostAndPathSeparatelyIsRecordedWithBoth() {
        var calls = recorded(() -> {
            try (var client = HttpClients.createMinimal()) {
                HttpGet request = new HttpGet("/p");
                request.addHeader("Accept", "text/plain");
                client.execute(HttpHost.create(URI.create(url)), request, response -> null);
            }
        });
        assertThat(calls).singleElement().satisfies(call -> {
            assertThat(call.url()).isEqualTo(url + "/p");
            assertThat(call.status()).isEqualTo(200);
        });
    }

    @Test
    void wrappedAndUnwrappedAsynchronousFailuresNameTheRealCause() {
        for (Throwable failure : List.of(new IOException(), new CompletionException(new IOException()))) {
            assertThat(recorded(() -> {
                Object token = HookHandler.enter(HttpClient.newHttpClient(), new Object[] {get(url)});
                HookHandler.exit(new Object[] {token, CompletableFuture.failedFuture(failure), null});
            })).singleElement().extracting(Invocation::error).isEqualTo("IOException");
        }
    }

    @Test
    void apacheHttpClient4IsRecordedWithStatusHeadersAndFailures() {
        var calls = recorded(() -> {
            try (var client = org.apache.http.impl.client.HttpClients.createMinimal()) {
                var request = new org.apache.http.client.methods.HttpGet("/p");
                request.addHeader("Accept", "text/plain");
                client.execute(org.apache.http.HttpHost.create(url), request).close();
            }
        });
        assertThat(calls).singleElement().satisfies(call -> {
            assertThat(call.url()).isEqualTo(url + "/p");
            assertThat(call.status()).isEqualTo(200);
        });

        assertThat(recorded(() -> {
            try (var client = org.apache.http.impl.client.HttpClients.custom().disableAutomaticRetries().build()) {
                client.execute(new org.apache.http.client.methods.HttpGet(deadUrl));
            }
        })).singleElement().extracting(Invocation::error).isEqualTo("HttpHostConnectException");
    }

    @Test
    void anUnreadableApacheHttpClient4RequestBreaksNothing() {
        assertThat(recorded(() -> {
            try (var client = org.apache.http.impl.client.HttpClients.createDefault()) {
                client.execute(org.apache.http.HttpHost.create(url), new org.apache.http.message.BasicHttpRequest("GET", "/a b"));
            }
        })).isEmpty();
    }

    @Test
    void webClientRequestsAreRecordedWithStatusCookiesAndFailures() {
        var calls = recorded(() -> WebClient.create(url).get().uri("/w").cookie("session", "a").retrieve().toBodilessEntity().block());
        assertThat(calls).singleElement().satisfies(call -> {
            assertThat(call.url()).isEqualTo(url + "/w");
            assertThat(call.status()).isEqualTo(200);
        });
        var other = recorded(() -> WebClient.create(url).get().uri("/w").cookie("session", "b").retrieve().toBodilessEntity().block());
        assertThat(other.getFirst().fingerprint()).isNotEqualTo(calls.getFirst().fingerprint());

        assertThat(recorded(() -> WebClient.create(deadUrl).get().retrieve().toBodilessEntity().block()))
                .singleElement().extracting(Invocation::error).isEqualTo("WebClientRequestException");
    }

    @Test
    void anAbandonedWebClientRequestIsRecordedAsCancelled() {
        WebClient never = WebClient.builder().clientConnector((method, uri, callback) -> Mono.never()).build();
        assertThat(recorded(() -> never.get().uri(url).retrieve().toBodilessEntity().block(Duration.ofMillis(50))))
                .singleElement().extracting(Invocation::error).isEqualTo("Cancelled");
    }

    @Test
    void aWebClientRequestThatCannotBeObservedIsReturnedUntouched() {
        Object publisher = Mono.empty();
        assertThat(HookHandler.observe("not a request", publisher)).isSameAs(publisher);

        ClientRequest unreadable = ClientRequest.create(HttpMethod.GET, URI.create("/no-host")).build();
        assertThat(recorded(() -> WebClientCalls.observe(HookHandler.RECORDERS, unreadable, Mono.empty()).block())).hasSize(0);
    }

    @Test
    void aFailureInsideTheWebClientPipelineNeverReachesTheApplication() {
        // no request to read: the publisher still works
        assertThat(WebClientCalls.observe(HookHandler.RECORDERS, null, Mono.empty()).block()).isNull();

        var done = new AtomicBoolean();
        var completions = new AtomicInteger();
        HttpCallRecorder.Call broken = (status, error) -> {
            completions.incrementAndGet();
            throw new IllegalStateException("recording bug");
        };
        assertThatCode(() -> {
            WebClientCalls.complete(done, broken, null, "first");
            WebClientCalls.complete(done, broken, null, "second"); // e.g. a cancel after the response
        }).doesNotThrowAnyException();
        assertThat(completions).hasValue(1);
    }

    @Test
    void aWebClientRequestInsideAnAlreadyRecordedCallIsNotRecordedAgain() {
        assertThat(recorded(() -> {
            Layers.push();
            try {
                WebClient.create(url).get().retrieve().toBodilessEntity().block();
            } finally {
                Layers.pop();
            }
        })).isEmpty();
    }

    private static void sendTwice(List<String> bodies, java.util.function.Function<String, Action> client) {
        List<Invocation> calls = recorded(() -> {
            for (String body : bodies) {
                client.apply(body).run();
            }
        });
        assertThat(calls).hasSize(2).noneMatch(Invocation::failed);
        assertThat(calls.stream().map(Invocation::fingerprint).distinct()).hasSize(bodies.getFirst() == null ? 1 : 2);
    }

    @Test
    void getsWithABodyAreNeverTakenToBeEqualAndGetsWithoutOneAre() {
        for (List<String> bodies : List.of(List.of("{1}", "{2}"), java.util.Arrays.asList(null, (String) null))) {
            for (var factory : List.of(new JdkClientHttpRequestFactory(),
                    new BufferingClientHttpRequestFactory(new JdkClientHttpRequestFactory()))) {
                RestClient spring = RestClient.builder().requestFactory(factory).build();
                sendTwice(bodies, body -> () -> {
                    var request = spring.method(HttpMethod.GET).uri(url);
                    (body == null ? request : request.body(body)).retrieve().toBodilessEntity();
                });
            }
            RestClient written = RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()).build();
            sendTwice(bodies, body -> () -> {
                var request = written.method(HttpMethod.GET).uri(url);
                (body == null ? request : request.body(out -> out.write(body.getBytes()))).retrieve().toBodilessEntity();
            });
            sendTwice(bodies, body -> () -> HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url))
                    .method("GET", body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                    .build(), HttpResponse.BodyHandlers.discarding()));
            sendTwice(bodies, body -> () -> {
                try (CloseableHttpClient client = HttpClients.createDefault()) {
                    HttpGet request = new HttpGet(url);
                    if (body != null) {
                        request.setEntity(new org.apache.hc.core5.http.io.entity.StringEntity(body));
                    }
                    client.execute(request, response -> null);
                }
            });
            sendTwice(bodies, body -> () -> {
                try (var client = org.apache.http.impl.client.HttpClients.createDefault()) {
                    var request = org.apache.http.client.methods.RequestBuilder.get(url);
                    if (body != null) {
                        request.setEntity(new org.apache.http.entity.StringEntity(body));
                    }
                    client.execute(request.build()).close();
                }
            });
            WebClient web = WebClient.create(url);
            sendTwice(bodies, body -> () -> {
                var request = web.method(HttpMethod.GET);
                (body == null ? request : request.bodyValue(body)).retrieve().toBodilessEntity().block();
            });
        }
    }

    @Test
    void anInterceptedCallCountsOnlyIfItWasSent() {
        var watching = new CallGuardInterceptor(CALLS);
        assertThat(recorded(() -> RestClient.builder().requestInterceptor(watching).build()
                .get().uri(url).retrieve().toBodilessEntity())).hasSize(1);
        assertThat(recorded(() -> RestClient.builder().requestInterceptor(watching)
                .requestInterceptor((request, body, execution) -> new MockClientHttpResponse(new byte[0], 200)).build()
                .get().uri(url).retrieve().toBodilessEntity())).isEmpty();
        // a request class of the application's or of a mock server is as good as sent
        assertThat(recorded(() -> RestClient.builder().requestInterceptor(watching).requestFactory((uri, method) -> {
            var request = new MockClientHttpRequest(method, uri);
            request.setResponse(new MockClientHttpResponse(new byte[0], 200));
            return request;
        }).build().get().uri(url).retrieve().toBodilessEntity())).hasSize(1);
    }

    @Test
    void callsOutsideAFlowAreIgnored() {
        assertThatCode(() -> HttpClient.newHttpClient().send(get(url), HttpResponse.BodyHandlers.discarding()))
                .doesNotThrowAnyException();
        assertThat(FLOWS.openFlows()).isZero();
    }

    @Test
    void anUnreadableResponseIsLoggedNotThrown() {
        assertThatCode(() -> recorded(() -> {
            Object token = HookHandler.enter(HttpClient.newHttpClient(), new Object[] {get(url)});
            HookHandler.exit(new Object[] {token, "not a response", null});
        })).doesNotThrowAnyException();
    }

    @Test
    void aJvmThatRefusesTheAgentOnlyCostsCoverage() {
        assertThatCode(() -> ClientInstrumentation.start(CALLS, () -> {
            throw new IllegalStateException("no agent here");
        })).doesNotThrowAnyException();
        assertThatCode(() -> new ClientInstrumentation.FailureLog()
                .onError("x.Unrelated", null, null, false, new IllegalStateException())).doesNotThrowAnyException();
        assertThatCode(() -> new ClientInstrumentation.FailureLog()
                .onError("org.apache.hc.Client", null, null, false, new IllegalStateException())).doesNotThrowAnyException();
    }
}
