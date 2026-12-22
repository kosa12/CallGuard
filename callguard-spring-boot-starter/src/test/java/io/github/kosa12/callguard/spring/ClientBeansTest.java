package io.github.kosa12.callguard.spring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.kosa12.callguard.spring.web.CallGuardInterceptor;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/** Clients declared as beans without a builder. */
@SuppressWarnings("removal")
class ClientBeansTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CallGuardAutoConfiguration.class))
            .withPropertyValues("callguard.reporting.json=false", "callguard.reporting.console=false");

    private static List<ClientHttpRequestInterceptor> interceptorsOf(RestClient client) {
        List<ClientHttpRequestInterceptor> found = new ArrayList<>();
        client.mutate().requestInterceptors(found::addAll);
        return found;
    }

    @Test
    void handMadeBeansAreInstrumentedOnceAndKeepTheirOwnInterceptors() {
        ClientHttpRequestInterceptor own = (request, body, execution) -> execution.execute(request, body);
        runner.withBean("template", RestTemplate.class, () -> new RestTemplate())
                .withBean("client", RestClient.class, () -> RestClient.builder().requestInterceptor(own).build())
                .run(context -> {
                    assertThat(context.getBean(RestTemplate.class).getInterceptors())
                            .filteredOn(CallGuardInterceptor.class::isInstance).hasSize(1);
                    assertThat(interceptorsOf(context.getBean(RestClient.class))).containsExactly(own,
                            context.getBean(CallGuardInterceptor.class));
                });
    }

    @Test
    void anAlreadyInstrumentedClientBeanIsNotReplaced() {
        RestClient[] original = new RestClient[1];
        runner.run(first -> {
            CallGuardInterceptor interceptor = first.getBean(CallGuardInterceptor.class);
            original[0] = RestClient.builder().requestInterceptor(interceptor).build();
        });
        runner.withBean("client", RestClient.class, () -> original[0])
                .run(context -> assertThat(context.getBean(RestClient.class)).isSameAs(original[0]));
    }

    @Test
    void aClientThatCannotBeCopiedIsLeftAlone() {
        RestClient stub = mock(RestClient.class); // mutate() returns null
        runner.withBean("client", RestClient.class, () -> stub)
                .run(context -> assertThat(context.getBean(RestClient.class)).isSameAs(stub));
    }
}
