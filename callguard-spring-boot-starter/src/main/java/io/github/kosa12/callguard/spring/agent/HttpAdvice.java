package io.github.kosa12.callguard.spring.agent;

import io.github.kosa12.callguard.hook.CallGuardHook;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.implementation.bytecode.assign.Assigner;

/** Code copied into the HTTP clients. {@code suppress} guarantees that a CallGuard bug never reaches the application. */
final class HttpAdvice {

    private HttpAdvice() {
    }

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static Object enter(@Advice.This Object client, @Advice.AllArguments Object[] arguments) {
        return CallGuardHook.enter(client, arguments);
    }

    @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
    static void exit(@Advice.Enter Object token, @Advice.Return(typing = Assigner.Typing.DYNAMIC) Object result,
                     @Advice.Thrown Throwable failure) {
        CallGuardHook.exit(token, result, failure);
    }
}
