package io.github.kosa12.callguard.spring.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class CurrentTestTest {

    @Test
    void endingATestThatNeverStartedCountsAsLast() {
        assertThat(CurrentTest.end()).isTrue();
    }

    @Test
    void anUnknownHeaderNamesNobodyWhenTwoTestsRun() {
        Object application = new Object();
        CurrentTest.start(application, "T.one");
        CompletableFuture.runAsync(() -> CurrentTest.start(application, "T.two"), task -> new Thread(task).start()).join();
        CompletableFuture<String> server = new CompletableFuture<>();
        new Thread(() -> server.complete(String.valueOf(CurrentTest.resolve("T.other", application)))).start();

        assertThat(server.join()).isEqualTo("null");
        assertThat(CurrentTest.end()).isFalse(); // T.two is still registered on its own thread
    }
}
