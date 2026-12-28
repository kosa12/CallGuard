package io.github.kosa12.callguard.spring.agent;

import io.github.kosa12.callguard.hook.CallGuardHook;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.implementation.bytecode.assign.Assigner;

/** Code copied into {@code WebClient}: the returned publisher is wrapped, so that each subscription is seen. */
final class PublisherAdvice {

    private PublisherAdvice() {
    }

    @Advice.OnMethodExit(suppress = Throwable.class)
    static void exit(@Advice.Argument(0) Object request,
                     @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object publisher) {
        publisher = CallGuardHook.observe(request, publisher);
    }
}
