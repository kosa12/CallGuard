package io.github.kosa12.callguard.core.record;

import io.github.kosa12.callguard.core.model.Frame;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Captures the application-level call path of the current thread, outermost frame first. */
public final class StackCapture {

    private static final List<String> INFRA = List.of("java.", "javax.", "jakarta.", "jdk.", "sun.", "com.sun.",
            "org.springframework.", "reactor.", "io.netty.", "org.apache.", "org.junit.", "org.eclipse.", "io.github.kosa12.callguard.");

    private final List<String> basePackages;

    /** @param basePackages application packages to keep; if empty, everything except known infrastructure is kept */
    public StackCapture(List<String> basePackages) {
        this.basePackages = List.copyOf(basePackages);
    }

    public List<Frame> capture() {
        List<Frame> frames = StackWalker.getInstance().walk(s -> s
                .filter(f -> keep(f.getClassName()))
                .map(f -> new Frame(f.getClassName(), f.getMethodName(), Objects.requireNonNullElse(f.getFileName(), "?"), f.getLineNumber()))
                .toList());
        List<Frame> out = new ArrayList<>(frames);
        Collections.reverse(out);
        return List.copyOf(out);
    }

    boolean keep(String cls) {
        if (cls.contains("$$") || cls.contains("$Proxy")) {
            return false; // CGLIB / JDK proxies
        }
        return basePackages.isEmpty()
                ? INFRA.stream().noneMatch(cls::startsWith)
                : basePackages.stream().anyMatch(cls::startsWith);
    }
}
