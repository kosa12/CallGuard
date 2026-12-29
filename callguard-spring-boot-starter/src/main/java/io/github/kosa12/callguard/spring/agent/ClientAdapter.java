package io.github.kosa12.callguard.spring.agent;

import io.github.kosa12.callguard.spring.web.HttpCallRecorder;
import java.lang.reflect.Field;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.client.AbstractBufferingClientHttpRequest;
import org.springframework.http.client.AbstractClientHttpRequest;
import org.springframework.http.client.AbstractStreamingClientHttpRequest;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.FastByteArrayOutputStream;
import org.springframework.util.ReflectionUtils;

/** Reads the request and status out of one client library's own types. */
interface ClientAdapter {

    HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, Object client, Object[] arguments) throws Exception;

    int status(Object response) throws Exception;

    /** @return null for a layer that must be ignored altogether */
    static ClientAdapter of(Object client) {
        if (client instanceof ClientHttpRequest) {
            // of other implementations, only the Spring requests they delegate to are recorded
            return client instanceof AbstractClientHttpRequest && !runsInterceptors(client) ? SPRING : null;
        }
        // Apache types are only touched when the client is an Apache one, so that they remain optional
        if (client instanceof java.net.http.HttpClient) {
            return JDK;
        }
        return isApache4(client.getClass()) ? new Apache4Adapter() : new ApacheAdapter();
    }

    /** The wrapper around interceptors: the request it delegates to is seen on its own, after they have run. */
    static boolean runsInterceptors(Object client) {
        return client.getClass().getSimpleName().equals("InterceptingClientHttpRequest");
    }

    /** By name, so that asking the question does not require the library. */
    private static boolean isApache4(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            if (c.getName().equals("org.apache.http.impl.client.CloseableHttpClient")) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param hasBody whether the request has a body. Reading it could consume it or run the application's serializer
     *                twice, so such a request is never taken to equal another one.
     */
    static HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, String method, URI uri, Map<String, List<String>> headers,
                                       boolean hasBody) {
        byte[] body = hasBody ? UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8) : null;
        for (HttpCallRecorder recorder : recorders) {
            HttpCallRecorder.Call call = recorder.begin(method, uri, headers, body);
            if (call != null) {
                return call;
            }
        }
        return null;
    }

    /** Spring offers no way to ask. A field that a later version no longer has counts as no body. */
    private static boolean hasBody(ClientHttpRequest request) {
        if (request instanceof AbstractStreamingClientHttpRequest) {
            return field(AbstractStreamingClientHttpRequest.class, "body", request) != null
                    || field(AbstractStreamingClientHttpRequest.class, "bodyStream", request) != null;
        }
        return request instanceof AbstractBufferingClientHttpRequest
                && field(AbstractBufferingClientHttpRequest.class, "bufferedOutput", request) instanceof FastByteArrayOutputStream out
                && out.size() > 0;
    }

    private static Object field(Class<?> type, String name, Object target) {
        Field field = ReflectionUtils.findField(type, name);
        if (field == null) {
            return null;
        }
        ReflectionUtils.makeAccessible(field);
        return ReflectionUtils.getField(field, target);
    }

    ClientAdapter SPRING = new ClientAdapter() {
        @Override
        public HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, Object client, Object[] arguments) {
            ClientHttpRequest request = (ClientHttpRequest) client;
            Map<String, List<String>> headers = new HashMap<>();
            request.getHeaders().forEach(headers::put);
            return ClientAdapter.begin(recorders, request.getMethod().name(), request.getURI(), headers, hasBody(request));
        }

        @Override
        public int status(Object response) throws java.io.IOException {
            return ((ClientHttpResponse) response).getStatusCode().value();
        }
    };

    ClientAdapter JDK = new ClientAdapter() {
        @Override
        public HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, Object client, Object[] arguments) {
            var request = (java.net.http.HttpRequest) arguments[0];
            return ClientAdapter.begin(recorders, request.method(), request.uri(), new HashMap<>(request.headers().map()),
                    request.bodyPublisher().filter(body -> body.contentLength() != 0).isPresent());
        }

        @Override
        public int status(Object response) {
            return ((java.net.http.HttpResponse<?>) response).statusCode();
        }
    };

    /** Apache HttpClient 5, classic API: {@code doExecute(HttpHost, ClassicHttpRequest, HttpContext)}. */
    final class ApacheAdapter implements ClientAdapter {
        @Override
        public HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, Object client, Object[] arguments) throws Exception {
            var target = (org.apache.hc.core5.http.HttpHost) arguments[0];
            var request = (org.apache.hc.core5.http.ClassicHttpRequest) arguments[1];
            URI uri = request.getUri();
            if (uri.getHost() == null) {
                uri = URI.create(target.toURI() + uri); // request given as a path, host given separately
            }
            Map<String, List<String>> headers = new HashMap<>();
            for (var header : request.getHeaders()) {
                headers.computeIfAbsent(header.getName(), n -> new ArrayList<>()).add(header.getValue());
            }
            return ClientAdapter.begin(recorders, request.getMethod(), uri, headers, request.getEntity() != null);
        }

        @Override
        public int status(Object response) {
            return ((org.apache.hc.core5.http.HttpResponse) response).getCode();
        }
    }

    /** Apache HttpClient 4: {@code doExecute(HttpHost, HttpRequest, HttpContext)}. */
    final class Apache4Adapter implements ClientAdapter {
        @Override
        public HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, Object client, Object[] arguments) {
            var target = (org.apache.http.HttpHost) arguments[0];
            var request = (org.apache.http.HttpRequest) arguments[1];
            URI uri = URI.create(request.getRequestLine().getUri());
            if (uri.getHost() == null) {
                uri = URI.create(target.toURI() + uri);
            }
            Map<String, List<String>> headers = new HashMap<>();
            for (var header : request.getAllHeaders()) {
                headers.computeIfAbsent(header.getName(), n -> new ArrayList<>()).add(header.getValue());
            }
            return ClientAdapter.begin(recorders, request.getRequestLine().getMethod(), uri, headers,
                    request instanceof org.apache.http.HttpEntityEnclosingRequest enclosing && enclosing.getEntity() != null);
        }

        @Override
        public int status(Object response) {
            return ((org.apache.http.HttpResponse) response).getStatusLine().getStatusCode();
        }
    }
}
