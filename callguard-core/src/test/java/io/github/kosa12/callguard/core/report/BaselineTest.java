package io.github.kosa12.callguard.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BaselineTest {

    private static Violation finding(String flow, String scheme, String host, int port, String path, String query) {
        Invocation call = new Invocation("i", "f", "GET", scheme, host, port, path, query, "fp", 200, 1, Instant.EPOCH,
                List.of(), null);
        return new Violation("HTTP001", "t", new FlowSnapshot("f", flow, "Test.name", List.of(call), 0), "request",
                List.of(call, call), 1, 1, Violation.Confidence.HIGH, "r");
    }

    private static Violation customer(String flowId, String id, int port) {
        return finding("GET /carts/" + flowId, "http", "localhost", port, "/customers/" + id, "");
    }

    @Test
    void differentIdsAndRandomPortsAreTheSameFinding() {
        Violation first = customer("7", "42", 50001);
        assertThat(Baseline.entry(first)).isEqualTo("HTTP001 | GET /carts/{id} | GET http://localhost/customers/{id}");
        assertThat(Baseline.of(List.of(Baseline.entry(first))).covers(customer("9", "57", 61234))).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "/u/550e8400-e29b-41d4-a716-446655440000, /u/{id}",
            "/u/507f1f77bcf86cd799439011/orders, /u/{id}/orders",
            "/u/ORD-2024-001, /u/{id}",
            "/api/v2/users, /api/v2/users",
            "/a/, /a/",
    })
    void idLikeSegmentsAreReplacedAndTheRestKept(String path, String expected) {
        assertThat(Baseline.entry(finding("GET /x", "http", "svc", 80, path, "")))
                .endsWith("GET http://svc" + expected);
    }

    @ParameterizedTest
    @CsvSource({
            "http, localhost, 8089, http://localhost",
            "http, 127.0.0.1, 8089, http://localhost",
            "http, [::1], 8089, http://localhost",
            "http, svc, 80, http://svc",
            "https, svc, 443, https://svc",
            "http, svc, 8080, http://svc:8080",
            "https, svc, 80, https://svc:80",
    })
    void onlyMeaningfulPortsAreKept(String scheme, String host, int port, String expected) {
        assertThat(Baseline.entry(finding("GET /x", scheme, host, port, "/p", null))).endsWith("GET " + expected + "/p");
    }

    @Test
    void aFindingWithoutCallsIsIdentifiedByItsDescription() {
        Violation custom = new Violation("CUSTOM", "t", new FlowSnapshot("f", "GET /x", null, List.of(), 0), "the whole flow",
                List.of(), 0, 0, Violation.Confidence.LOW, "r");
        assertThat(Baseline.entry(custom)).isEqualTo("CUSTOM | GET /x | the whole flow");
    }

    @Test
    void queryValuesAreDroppedButNamesMatter() {
        assertThat(Baseline.entry(finding("GET /x", "http", "svc", 80, "/p", "b=2&a=1&a=9&flag")))
                .endsWith("/p?a&b&flag");
    }

    @Test
    void anythingElseThatDiffersIsANewFinding() {
        Baseline baseline = Baseline.of(List.of("HTTP001 | GET /carts/{id} | GET http://localhost/customers/{id}"));
        assertThat(baseline.covers(finding("GET /orders/1", "http", "localhost", 1, "/customers/1", ""))).isFalse();
        assertThat(baseline.covers(finding("POST /carts/1", "http", "localhost", 1, "/customers/1", ""))).isFalse();
        assertThat(baseline.covers(finding("GET /carts/1", "http", "other", 80, "/customers/1", ""))).isFalse();
        assertThat(baseline.covers(finding("GET /carts/1", "http", "localhost", 1, "/customers/1/address", ""))).isFalse();
        assertThat(baseline.covers(finding("GET /carts/1", "http", "localhost", 1, "/customers/1", "full=true"))).isFalse();
    }

    @Test
    void aStarStandsForOneSegmentOnly() {
        Baseline baseline = Baseline.of(List.of("# names are not recognisable as IDs", "",
                "  HTTP001 | GET /x | GET http://svc/users/*  "));
        assertThat(baseline.covers(finding("GET /x", "http", "svc", 80, "/users/alice", ""))).isTrue();
        assertThat(baseline.covers(finding("GET /x", "http", "svc", 80, "/users/alice/pets", ""))).isFalse();
        assertThat(baseline.covers(finding("GET /x", "http", "svc", 80, "/users/alice", "a=1"))).isFalse();
    }

    @Test
    void addingWritesEachNewFindingOnceAndKeepsWhatWasThere(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("nested/baseline.txt");
        Baseline.add(file, List.of(customer("1", "1", 1), customer("2", "2", 2)));
        Path ordinary = Files.writeString(dir.resolve("ordinary"), "");
        assertThat(Files.getPosixFilePermissions(file)).isEqualTo(Files.getPosixFilePermissions(ordinary));
        assertThat(Files.readAllLines(file)).filteredOn(l -> !l.startsWith("#"))
                .containsExactly("HTTP001 | GET /carts/{id} | GET http://localhost/customers/{id}");

        Files.writeString(file, "# ours\nHTTP001 | GET /x | GET http://svc/users/*\n");
        Baseline.add(file, List.of(finding("GET /x", "http", "svc", 80, "/users/bob", ""), customer("3", "3", 3)));
        assertThat(Files.readAllLines(file)).containsExactly("# ours", "HTTP001 | GET /x | GET http://svc/users/*",
                "HTTP001 | GET /carts/{id} | GET http://localhost/customers/{id}");
        assertThat(dir.resolve("nested").toFile().list()).containsExactly("baseline.txt");
    }
}
