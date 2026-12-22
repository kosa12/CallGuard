package io.github.kosa12.callguard.core.record;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import java.util.List;

class StackCaptureTest {

    @Test
    void withoutBasePackagesOnlyInfrastructureAndProxiesAreDropped() {
        StackCapture all = new StackCapture(List.of());
        // this test's own package counts as infrastructure, so only check what must never appear
        assertThat(all.capture()).noneMatch(f -> f.className().startsWith("java.") || f.className().startsWith("org.junit."));
        assertThat(all.keep(StackCaptureTest.class.getName())).isFalse();
        assertThat(all.keep("com.acme.Service$$SpringCGLIB$$0")).isFalse();
        assertThat(all.keep("jdk.proxy2.$Proxy12")).isFalse();
        assertThat(all.keep("com.acme.Service")).isTrue();
    }

    @Test
    void basePackagesLimitTheFrames() {
        assertThat(new StackCapture(List.of("com.acme")).capture()).isEmpty();
    }
}
