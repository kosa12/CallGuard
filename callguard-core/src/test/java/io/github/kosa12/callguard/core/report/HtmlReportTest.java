package io.github.kosa12.callguard.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class HtmlReportTest {

    private static Violation finding(String entryPoint, String route, String test, String path,
                                     Violation.Confidence confidence) {
        Invocation call = new Invocation("i", "f", "GET", "http", "svc", 80, path, "", "fp", 200, 7, Instant.EPOCH,
                List.of(new Frame("com.example.Shop", "buy", "Shop.java", 3)), null);
        return new Violation("HTTP001", "Redundant", new FlowSnapshot("f", entryPoint, test, List.of(call), 0, route),
                "GET http://svc" + path, List.of(call, call), 1, 7, confidence, "Reuse it.");
    }

    private static Violation finding(String test, String path, Violation.Confidence confidence) {
        return finding("GET /x", null, test, path, confidence);
    }

    @Test
    void identicalFindingsAreShownOnceWithEveryTestThatHitThem() {
        String html = HtmlReport.render(3, 6, List.of(finding("B.second", "/c/2", Violation.Confidence.HIGH),
                finding("A.first", "/c/1", Violation.Confidence.HIGH), finding(null, "/c/3", Violation.Confidence.HIGH)),
                v -> false);
        assertThat(html).containsOnlyOnce("<h3 ")
                .contains("<td>3</td><td>6</td><td>1</td><td>3</td>", "<code>A.first</code>, <code>B.second</code>",
                        "Shop.buy(Shop.java:3)", "Call 2 (7 ms)", "same call path", "Reuse it.",
                        "<pre>HTTP001 | GET /x | GET http://svc/c/{id}</pre>", "<td>3</td><td>no</td>")
                .doesNotContain("class=\"warning\"", "<a href=\"sources");
    }

    @Test
    void theMatchedRouteGroupsNamesThatDoNotLookLikeIds() {
        String html = HtmlReport.render(2, 4, List.of(
                finding("GET /users/alice", "GET /users/{name}", "t", "/rates", Violation.Confidence.HIGH),
                finding("GET /users/bob", "GET /users/{name}", "t", "/rates", Violation.Confidence.HIGH)), v -> false);
        assertThat(html).containsOnlyOnce("<h3 ")
                .contains("<tr><td><code>GET /users/{name}</code></td><td>2</td></tr>")
                // the real path stays in the details, and both baseline lines are offered
                .contains("in <code>GET /users/alice</code></h3>",
                        "HTTP001 | GET /users/alice | GET http://svc/rates\nHTTP001 | GET /users/bob | GET http://svc/rates");
    }

    @Test
    void whatNeedsAttentionComesFirst() {
        String html = HtmlReport.render(1, 6, List.of(finding("t", "/accepted", Violation.Confidence.HIGH),
                finding("t", "/low", Violation.Confidence.LOW), finding("t", "/high", Violation.Confidence.HIGH)),
                v -> v.request().endsWith("/accepted"));
        assertThat(html.indexOf("svc/high</code>")).isLessThan(html.indexOf("svc/low</code>"));
        assertThat(html.indexOf("svc/low</code>")).isLessThan(html.indexOf("svc/accepted</code>"));
        assertThat(html).containsOnlyOnce("<td>yes</td>");
    }

    @Test
    void framesLinkToTheirSourceWhenThereIsOne() {
        String html = HtmlReport.render(1, 2, List.of(finding("t", "/a", Violation.Confidence.LOW)), v -> false,
                (finding, frame) -> "sources/com/example/Shop.java.html#L" + frame.line());
        assertThat(html).contains("<a href=\"sources/com/example/Shop.java.html#L3\">Shop.buy(Shop.java:3)</a>");
    }

    @Test
    void textFromRequestsCannotBecomeMarkup() {
        String html = HtmlReport.render(1, 2,
                List.of(finding("<script>alert(1)</script>", "/a\"&<b>", Violation.Confidence.LOW)), v -> false);
        assertThat(html).doesNotContain("<script", "<b>\"", "/a\"")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;", "/a&quot;&amp;&lt;b&gt;");
    }

    @Test
    void saysWhenThereWasNothingToCheckOrNothingWrong() {
        assertThat(HtmlReport.render(0, 0, List.of(), v -> false)).contains("No incoming requests");
        assertThat(HtmlReport.render(1, 0, List.of(), v -> false)).contains("No outgoing calls");
        assertThat(HtmlReport.render(1, 1, List.of(), v -> false)).contains("No redundant calls found");
    }

    @Test
    void aCustomFindingWithoutCallsOrTestStillRenders() {
        Violation custom = new Violation("CUSTOM", "t", new FlowSnapshot("f", "GET /x", null, List.of(), 0), "the whole flow",
                List.of(), 0, 0, Violation.Confidence.MEDIUM, "r");
        assertThat(HtmlReport.render(1, 1, List.of(custom), v -> false))
                .contains("the whole flow").doesNotContain("Tests:", "Call 1");
    }
}
