package io.github.kosa12.callguard.core.model;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import java.util.Map;

class ModelTest {

    private Invocation invocation(String scheme, int port, Integer status, String error) {
        return new Invocation("i", "f", "GET", scheme, "h", port, "/p", "", "fp", status, 1, Instant.EPOCH, List.of(), error);
    }

    @Test
    void urlOmitsOnlyTheSchemesDefaultPort() {
        assertThat(invocation("http", 80, 200, null).url()).isEqualTo("http://h/p");
        assertThat(invocation("https", 443, 200, null).url()).isEqualTo("https://h/p");
        assertThat(invocation("http", 443, 200, null).url()).isEqualTo("http://h:443/p");
        assertThat(invocation("https", 80, 200, null).url()).isEqualTo("https://h:80/p");
    }

    @Test
    void failureMeansErrorMissingStatusOrErrorStatus() {
        assertThat(invocation("http", 80, 200, null).failed()).isFalse();
        assertThat(invocation("http", 80, 200, "IOException").failed()).isTrue();
        assertThat(invocation("http", 80, null, null).failed()).isTrue();
        assertThat(invocation("http", 80, 400, null).failed()).isTrue();
    }

    @Test
    void framesAreTheSameMethodOnlyWithSameClassAndName() {
        Frame frame = new Frame("a.B", "m", "B.java", 1);
        assertThat(frame.sameMethod(new Frame("a.B", "m", "B.java", 9))).isTrue();
        assertThat(frame.sameMethod(new Frame("a.C", "m", "C.java", 1))).isFalse();
        assertThat(frame.sameMethod(new Frame("a.B", "n", "B.java", 1))).isFalse();
    }

    @Test
    void displayedQueryIsSortedAndMasksSecrets() {
        assertThat(request(Map.of()).displayQuery()).isEmpty();
        assertThat(request(Map.of("page", List.of("1", "2"), "api_key", List.of("abc"))).displayQuery())
                .isEqualTo("?api_key=***&page=1&page=2");
        for (String name : List.of("pwd", "passwd", "Password", "jwt", "credentials", "X-Amz-Credential")) {
            assertThat(request(Map.of(name, List.of("abc"))).displayQuery()).isEqualTo("?" + name + "=***");
        }
    }

    private RequestDescriptor request(Map<String, List<String>> query) {
        return new RequestDescriptor("GET", "http", "h", 80, "/p", query, Map.of(), null);
    }
}
