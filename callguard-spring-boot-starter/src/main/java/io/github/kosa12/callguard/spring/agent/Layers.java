package io.github.kosa12.callguard.spring.agent;

/**
 * One call passes through several layers (interceptor, Spring request, HTTP library). Only the outermost records it;
 * this counts how deep the current thread is.
 */
public final class Layers {

    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    /** Requests this thread has handed to an HTTP library so far, recorded or not. */
    private static final ThreadLocal<Integer> SENT = ThreadLocal.withInitial(() -> 0);

    private Layers() {
    }

    public static boolean nested() {
        return DEPTH.get() > 0;
    }

    /** Unchanged across an interceptor's call when another interceptor answered it, for example from a cache. */
    public static int sent() {
        return SENT.get();
    }

    static void countSent() {
        SENT.set(SENT.get() + 1);
    }

    public static void push() {
        DEPTH.set(DEPTH.get() + 1);
    }

    public static void pop() {
        DEPTH.set(DEPTH.get() - 1);
    }
}
