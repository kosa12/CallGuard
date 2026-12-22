package io.github.kosa12.callguard.core.fingerprint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.Set;
import io.github.kosa12.callguard.core.model.RequestDescriptor;

class DefaultFingerprintStrategyTest {

    private static RequestDescriptor request(Map<String, List<String>> query, Map<String, List<String>> headers, byte[] body) {
        return new RequestDescriptor("get", "HTTP", "Host", 80, "/p", query, headers, body);
    }

    @Test
    void onlyMeaningfulPartsChangeTheFingerprint() {
        var strategy = new DefaultFingerprintStrategy(DefaultFingerprintStrategy.DEFAULT_HEADERS, Set.of("Ts"));
        String base = strategy.fingerprint(request(Map.of("ts", List.of("1")), Map.of("X-Trace-Id", List.of("1")), null));

        assertThat(strategy.fingerprint(request(Map.of("ts", List.of("2")), Map.of("X-Trace-Id", List.of("2")), null))).isEqualTo(base);
        assertThat(strategy.fingerprint(request(Map.of("q", List.of("1")), Map.of(), null))).isNotEqualTo(base);
        assertThat(strategy.fingerprint(request(Map.of(), Map.of("Authorization", List.of("x")), null))).isNotEqualTo(base);
        assertThat(strategy.fingerprint(request(Map.of(), Map.of(), new byte[] {1}))).isNotEqualTo(base);
    }

    @Test
    void defaultConstructorIgnoresNoQueryParameter() {
        var strategy = new DefaultFingerprintStrategy();
        assertThat(strategy.fingerprint(request(Map.of("ts", List.of("1")), Map.of(), null)))
                .isNotEqualTo(strategy.fingerprint(request(Map.of("ts", List.of("2")), Map.of(), null)));
    }

    @Test
    void unknownHashAlgorithmIsNotSwallowed() {
        assertThatThrownBy(() -> DefaultFingerprintStrategy.hash("nope", new byte[0])).isInstanceOf(IllegalStateException.class);
    }
}
