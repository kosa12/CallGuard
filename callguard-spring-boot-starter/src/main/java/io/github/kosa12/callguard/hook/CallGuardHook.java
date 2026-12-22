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

    private CallGuardHook() {
    }

    public static Object enter(Object client, Object[] arguments) {
        BiFunction<Object, Object[], Object> handler = onEnter;
        return handler == null ? null : handler.apply(client, arguments);
    }

    public static void exit(Object token, Object result, Throwable failure) {
        Consumer<Object[]> handler = onExit;
        if (handler != null && token != null) {
            handler.accept(new Object[] {token, result, failure});
        }
    }
}
