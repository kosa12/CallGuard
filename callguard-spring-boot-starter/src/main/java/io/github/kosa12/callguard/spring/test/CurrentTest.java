package io.github.kosa12.callguard.spring.test;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Which test does an incoming request belong to? Tests and server threads share only the JVM, so the running tests
 * live in one JVM-wide map (a deliberate global), keyed by test thread and tagged with the test's application context.
 * In order of certainty: the request is on the test's own thread (MockMvc); it carries the name of a running test
 * (clients built by Spring); only one test is running against this application. Otherwise null: never a guess.
 */
public final class CurrentTest {

    public static final String HEADER = "X-CallGuard-Test";

    private record Running(Object context, String name) {
    }

    private static final Map<Thread, Running> RUNNING = new HashMap<>();

    private CurrentTest() {
    }

    static synchronized void start(Object context, String name) {
        RUNNING.put(Thread.currentThread(), new Running(context, name));
    }

    /** Ends this thread's test; true if no other test is still running against the same application context. */
    static synchronized boolean end() {
        Running ended = RUNNING.remove(Thread.currentThread());
        return ended == null || ended.context() == null
                || RUNNING.values().stream().noneMatch(r -> r.context() == ended.context());
    }

    /** The header value to tag the test's own outgoing request with, or null if this is not a test thread. */
    public static synchronized String headerValue() {
        Running mine = RUNNING.get(Thread.currentThread());
        return mine == null ? null : URLEncoder.encode(mine.name(), StandardCharsets.UTF_8);
    }

    public static synchronized String resolve(String header, Object context) {
        Running mine = RUNNING.get(Thread.currentThread());
        if (mine != null) {
            return mine.name();
        }
        List<String> names = RUNNING.values().stream().filter(r -> Objects.equals(r.context(), context))
                .map(Running::name).distinct().toList();
        if (header != null) {
            // only a running test's name is accepted: the header is input, and it ends up in reports
            for (String name : names) {
                if (URLEncoder.encode(name, StandardCharsets.UTF_8).equals(header)) {
                    return name;
                }
            }
        }
        return names.size() == 1 ? names.getFirst() : null;
    }
}
