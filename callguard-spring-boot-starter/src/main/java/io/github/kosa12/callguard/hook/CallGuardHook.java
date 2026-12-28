package io.github.kosa12.callguard.hook;

import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * The only class the rewritten HTTP clients call. The agent puts it on the bootstrap class path so that even the JDK's
 * own HttpClient can see it, which is why it uses nothing but JDK types. Do not reference it before the agent has
 * done that.
 */
public final class CallGuardHook {

    public static volatile BiFunction<Object, Object[], Object> onEnter;
    public static volatile Consumer<Object[]> onExit;

    public static volatile BiFunction<Object, Object, Object> onPublisher;

    private CallGuardHook() {
    }

    public static Object enter(Object client, Object[] arguments) {
        BiFunction<Object, Object[], Object> handler = onEnter;
        return handler == null ? null : handler.apply(client, arguments);
    }

    /** For clients that only send when subscribed: returns the publisher to use in place of {@code publisher}. */
    public static Object observe(Object request, Object publisher) {
        BiFunction<Object, Object, Object> handler = onPublisher;
        return handler == null ? publisher : handler.apply(request, publisher);
    }

    public static void exit(Object token, Object result, Throwable failure) {
        Consumer<Object[]> handler = onExit;
        if (handler != null && token != null) {
            handler.accept(new Object[] {token, result, failure});
        }
    }
}
