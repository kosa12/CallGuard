package com.example.shop.scenarios;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.shop.support.ShopTestSupport;
import io.github.kosa12.callguard.spring.report.RunReport;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** The written reports, from a real request: endpoints grouped by route, call paths linked to the source. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "callguard.reporting.output-directory=target/report-test")
class ReportTest extends ShopTestSupport {

    @Test
    void theCallPathLinksToTheHighlightedSourceLine() throws IOException {
        placeOrder();
        awaitFlows(1);
        RunReport.writeAll(); // normally happens when the test JVM exits

        String page = "sources/f1/com/example/shop/order/OrderService.java.html";
        assertThat(Files.readString(Path.of("target/report-test/report.html"))).contains("href=\"" + page + "#L25\"");
        assertThat(Files.readString(Path.of("target/report-test", page)))
                .contains("<tr id=\"L25\" class=\"hit\">", "customers.getCustomer(request.customerId())", "Paths diverge here:");
        assertThat(Files.readString(Path.of("target/report-test/report.json")))
                .containsPattern("\"violationsByEntryPoint\": \\{\\s*\"POST /orders\": 1");
    }
}
