package io.github.kosa12.callguard.spring.agent;

import io.github.kosa12.callguard.spring.web.HttpCallRecorder;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpResponse;

/** Reads the request and status out of one client library's own types. */
interface ClientAdapter {

    HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, Object client, Object[] arguments) throws Exception;

    int status(Object response) throws Exception;

    /** @return null for a layer that must be ignored altogether */
    static ClientAdapter of(Object client) {
        if (client instanceof ClientHttpRequest) {
            // the wrapper around interceptors: the request it delegates to is seen on its own, after they have run
            return client.getClass().getSimpleName().equals("InterceptingClientHttpRequest") ? null : SPRING;
        }
        // Apache types are only touched when the client is an Apache one, so that they remain optional
        if (client instanceof java.net.http.HttpClient) {
            return JDK;
        }
        return isApache4(client.getClass()) ? new Apache4Adapter() : new ApacheAdapter();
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

    private static HttpCallRecorder.Call first(List<HttpCallRecorder> recorders, String method, URI uri,
                                               Map<String, List<String>> headers) {
        for (HttpCallRecorder recorder : recorders) {
            HttpCallRecorder.Call call = recorder.begin(method, uri, headers, null);
            if (call != null) {
                return call;
            }
        }
        return null;
    }

    static HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, String method, URI uri, Map<String, List<String>> headers) {
        return first(recorders, method, uri, headers);
    }

    ClientAdapter SPRING = new ClientAdapter() {
        @Override
        public HttpCallRecorder.Call begin(List<HttpCallRecorder> recorders, Object client, Object[] arguments) {
            ClientHttpRequest request = (ClientHttpRequest) client;
            Map<String, List<String>> headers = new HashMap<>();
            request.getHeaders().forEach(headers::put);
            return ClientAdapter.begin(recorders, request.getMethod().name(), request.getURI(), headers);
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
            return ClientAdapter.begin(recorders, request.method(), request.uri(), new HashMap<>(request.headers().map()));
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
            return ClientAdapter.begin(recorders, request.getMethod(), uri, headers);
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
            return ClientAdapter.begin(recorders, request.getRequestLine().getMethod(), uri, headers);
        }

        @Override
        public int status(Object response) {
            return ((org.apache.http.HttpResponse) response).getStatusLine().getStatusCode();
        }
    }
}
