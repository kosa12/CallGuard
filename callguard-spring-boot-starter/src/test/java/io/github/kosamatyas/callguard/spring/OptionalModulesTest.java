package io.github.kosamatyas.callguard.spring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** An application without spring-boot-restclient must still start: Spring introspects the config's methods. */
class OptionalModulesTest {

    @Test
    void autoConfigurationIsIntrospectableWithoutSpringBootRestClient() throws Exception {
        String[] all = System.getProperty("java.class.path").split(File.pathSeparator);
        URL[] without = Arrays.stream(all).filter(e -> !e.contains("spring-boot-restclient"))
                .map(e -> {
                    try {
                        return Path.of(e).toUri().toURL();
                    } catch (java.net.MalformedURLException x) {
                        throw new IllegalStateException(x);
                    }
                }).toArray(URL[]::new);
        assertThat(without).hasSizeLessThan(all.length); // otherwise this test proves nothing

        // a FilteredClassLoader cannot do this: the config class must be *defined* by the restricted loader
        try (URLClassLoader loader = new URLClassLoader(without, ClassLoader.getPlatformClassLoader())) {
            Class<?> config = loader.loadClass(CallGuardAutoConfiguration.class.getName());
            assertThatCode(config::getDeclaredMethods).doesNotThrowAnyException();
        }
    }
}
