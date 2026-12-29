package io.github.kosa12.callguard.spring.agent;

import static net.bytebuddy.matcher.ElementMatchers.hasSuperType;
import static net.bytebuddy.matcher.ElementMatchers.isAbstract;
import static net.bytebuddy.matcher.ElementMatchers.named;
import static net.bytebuddy.matcher.ElementMatchers.nameStartsWith;
import static net.bytebuddy.matcher.ElementMatchers.namedOneOf;
import static net.bytebuddy.matcher.ElementMatchers.not;
import static net.bytebuddy.matcher.ElementMatchers.takesArguments;

import io.github.kosa12.callguard.spring.web.HttpCallRecorder;
import java.io.File;
import java.io.IOException;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.description.type.TypeDescription;
import net.bytebuddy.dynamic.ClassFileLocator;
import net.bytebuddy.dynamic.loading.ClassInjector;
import net.bytebuddy.matcher.ElementMatcher;
import net.bytebuddy.pool.TypePool;
import net.bytebuddy.utility.JavaModule;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.NonNull;

/**
 * Rewrites the HTTP clients themselves, so that they are watched however they were created: Spring's request classes
 * (every RestTemplate and RestClient), WebClient, Apache HttpClient 4 and 5 and the JDK HttpClient. The rewriting happens once per JVM
 * and stays; each application context only registers and unregisters its recorder.
 */
public final class ClientInstrumentation implements AutoCloseable {

    private static final String HOOK = "io.github.kosa12.callguard.hook.CallGuardHook";
    private static final Log log = LogFactory.getLog(ClientInstrumentation.class);
    private static final List<String> CLIENT_PACKAGES =
            List.of("org.springframework.http.client.", "org.springframework.web.reactive.", "org.apache.hc.", "org.apache.http.",
            "jdk.internal.net.http.");
    private static boolean installed;

    private final HttpCallRecorder recorder;

    private ClientInstrumentation(HttpCallRecorder recorder) {
        this.recorder = recorder;
    }

    /** Never fails the application: if the JVM refuses an agent, only Spring-provided clients are watched. */
    public static ClientInstrumentation start(HttpCallRecorder recorder) {
        return start(recorder, ClientInstrumentation::install);
    }

    static ClientInstrumentation start(HttpCallRecorder recorder, Installer installer) {
        try {
            installer.install();
            HookHandler.RECORDERS.add(recorder);
        } catch (Exception | LinkageError e) {
            log.warn("CallGuard could not instrument HTTP clients; only clients provided by Spring are watched", e);
        }
        return new ClientInstrumentation(recorder);
    }

    /** Whether the rewritten clients report to this recorder, so that a request they did not see was never sent. */
    public static boolean watches(HttpCallRecorder recorder) {
        return HookHandler.RECORDERS.contains(recorder);
    }

    @FunctionalInterface
    interface Installer {
        void install() throws Exception;
    }

    @Override
    public void close() {
        HookHandler.RECORDERS.remove(recorder);
    }

    private static synchronized void install() throws IOException, ReflectiveOperationException {
        if (installed) {
            return;
        }
        Instrumentation instrumentation = ByteBuddyAgent.install();
        putHookOnBootClassPath(instrumentation);
        Class<?> hook = Class.forName(HOOK, true, null);
        hook.getField("onEnter").set(null, (java.util.function.BiFunction<Object, Object[], Object>) HookHandler::enter);
        hook.getField("onExit").set(null, (java.util.function.Consumer<Object[]>) HookHandler::exit);

        hook.getField("onPublisher").set(null, (java.util.function.BiFunction<Object, Object, Object>) HookHandler::observe);

        new AgentBuilder.Default()
                .disableClassFormatChanges()
                .with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                .ignore(nameStartsWith("net.bytebuddy."))
                .with(new FailureLog())
                .assureReadEdgeFromAndTo(instrumentation, hook) // the JDK's http module must be able to call the hook
                .type(hasSuperType(named("org.springframework.http.client.ClientHttpRequest"))) // also mocks and custom ones
                .transform(advise(named("execute").and(takesArguments(0)).and(not(isAbstract()))))
                .type(hasSuperType(named("org.apache.hc.client5.http.impl.classic.CloseableHttpClient")))
                .transform(advise(named("doExecute").and(takesArguments(3)).and(not(isAbstract()))))
                .type(hasSuperType(named("org.apache.http.impl.client.CloseableHttpClient")))
                .transform(advise(named("doExecute").and(takesArguments(3)).and(not(isAbstract()))))
                .type(named("org.springframework.web.reactive.function.client.ExchangeFunctions$DefaultExchangeFunction"))
                .transform((builder, type, loader, module, domain) ->
                        builder.visit(Advice.to(PublisherAdvice.class).on(named("exchange").and(takesArguments(1)))))
                .type(named("jdk.internal.net.http.HttpClientFacade"))
                .transform(advise(namedOneOf("send", "sendAsync")))
                .installOn(instrumentation);
        installed = true;
    }

    private static AgentBuilder.Transformer advise(ElementMatcher<? super MethodDescription> methods) {
        return (builder, type, loader, module, domain) ->
                builder.visit(Advice.to(HttpAdvice.class).on(methods));
    }

    /** A client that cannot be rewritten is silently unwatched unless someone says so. */
    static final class FailureLog extends AgentBuilder.Listener.Adapter {
        @Override
        public void onError(String typeName, ClassLoader loader, JavaModule module, boolean loaded, @NonNull Throwable failure) {
            // Byte Buddy inspects every class; only a failure on one of the client libraries costs anything
            String message = "CallGuard cannot watch " + typeName + "; its calls are not recorded";
            if (CLIENT_PACKAGES.stream().anyMatch(typeName::startsWith)) {
                log.warn(message, failure);
            } else {
                log.debug(message, failure);
            }
        }
    }

    /** Read as bytes, not loaded: the class must first be defined by the bootstrap loader. */
    private static void putHookOnBootClassPath(Instrumentation instrumentation) throws IOException {
        ClassFileLocator locator = ClassFileLocator.ForClassLoader.of(ClientInstrumentation.class.getClassLoader());
        TypeDescription type = TypePool.Default.of(locator).describe(HOOK).resolve();
        File directory = Files.createTempDirectory("callguard-hook").toFile();
        directory.deleteOnExit();
        ClassInjector.UsingInstrumentation.of(directory, ClassInjector.UsingInstrumentation.Target.BOOTSTRAP, instrumentation)
                .inject(Map.of(type, locator.locate(HOOK).resolve()));
    }
}
