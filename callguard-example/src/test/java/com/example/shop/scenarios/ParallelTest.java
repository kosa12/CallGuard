package com.example.shop.scenarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.example.shop.support.ShopTestSupport;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.testkit.engine.EngineTestKit;
import org.junit.platform.testkit.engine.Events;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;

/**
 * Tests running at the same time: the one with the duplicate must fail, the clean one must pass. Every fixture pair
 * meets at a barrier before and after its request, so the two tests are guaranteed to overlap.
 */
class ParallelTest {

    static final CyclicBarrier BARRIER = new CyclicBarrier(2);

    static void meet() throws Exception {
        BARRIER.await(30, TimeUnit.SECONDS);
    }

    private static Events run(Class<?>... fixtures) {
        BARRIER.reset();
        return EngineTestKit.engine("junit-jupiter")
                .selectors(List.of(fixtures).stream().map(c -> selectClass(c)).toList())
                .configurationParameter("junit.jupiter.execution.parallel.enabled", "true")
                .configurationParameter("junit.jupiter.execution.parallel.mode.default", "concurrent")
                .configurationParameter("junit.jupiter.execution.parallel.config.strategy", "fixed")
                .configurationParameter("junit.jupiter.execution.parallel.config.fixed.parallelism", "4")
                .execute().testEvents();
    }

    private static List<String> failureMessages(Events events) {
        return events.failed().stream()
                .map(e -> e.getRequiredPayload(TestExecutionResult.class).getThrowable().orElseThrow().getMessage())
                .toList();
    }

    private static void onlyTheDuplicatingTestFails(Events events) {
        events.assertStatistics(s -> s.started(2).succeeded(1).failed(1));
        assertThat(failureMessages(events)).singleElement().asString()
                .contains("violation(s) in", ".duplicates", "GET /scenario/same-method")
                .doesNotContain("may belong to another test");
    }

    @Test
    void mockMvc() {
        onlyTheDuplicatingTestFails(run(MockMvcFixture.class));
    }

    @Test
    void springBuiltClientAgainstOneSharedServer() {
        onlyTheDuplicatingTestFails(run(SpringClientFixture.class));
    }

    @Test
    void plainClientAgainstSeparateApplications() {
        onlyTheDuplicatingTestFails(run(DuplicatingAppFixture.class, CleanAppFixture.class));
    }

    // Nothing links a plain client's request to its test here, so CallGuard must say so and not pick a name.
    @Test
    void plainClientAgainstOneSharedServerIsReportedAsUnattributed() {
        Events events = run(PlainClientFixture.class);

        events.assertStatistics(s -> s.started(2).succeeded(1).failed(1));
        assertThat(failureMessages(events)).singleElement().asString().contains("may belong to another test");
    }

    @SpringBootTest(properties = {"callguard.mode=FAIL", "spring.application.name=parallel-mockmvc"})
    @AutoConfigureMockMvc
    static class MockMvcFixture extends ShopTestSupport {
        @Autowired MockMvc mvc;

        @Test
        void duplicates() throws Exception {
            meet();
            mvc.perform(get("/scenario/same-method"));
            meet();
        }

        @Test
        void clean() throws Exception {
            meet();
            mvc.perform(get("/scenario/single"));
            meet();
        }
    }

    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {"callguard.mode=FAIL", "spring.application.name=parallel-spring-client"})
    static class SpringClientFixture extends ShopTestSupport {
        @Autowired RestClient.Builder builder;

        private void send(String path) throws Exception {
            RestClient springClient = builder.clone().baseUrl("http://localhost:" + port).build();
            meet();
            springClient.get().uri(path).retrieve().body(String.class);
            meet();
        }

        @Test
        void duplicates() throws Exception {
            send("/scenario/same-method");
        }

        @Test
        void clean() throws Exception {
            send("/scenario/single");
        }
    }

    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {"callguard.mode=FAIL", "spring.application.name=parallel-plain"})
    static class PlainClientFixture extends ShopTestSupport {
        @Test
        void duplicates() throws Exception {
            meet();
            call("/scenario/same-method");
            meet();
        }

        @Test
        void clean() throws Exception {
            meet();
            call("/scenario/single");
            meet();
        }
    }

    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {"callguard.mode=FAIL", "spring.application.name=parallel-app-one"})
    static class DuplicatingAppFixture extends ShopTestSupport {
        @Test
        void duplicates() throws Exception {
            meet();
            call("/scenario/same-method");
            meet();
        }
    }

    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {"callguard.mode=FAIL", "spring.application.name=parallel-app-two"})
    static class CleanAppFixture extends ShopTestSupport {
        @Test
        void clean() throws Exception {
            meet();
            call("/scenario/single");
            meet();
        }
    }
}
