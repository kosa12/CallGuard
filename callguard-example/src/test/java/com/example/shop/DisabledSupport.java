package com.example.shop;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kosamatyas.callguard.spring.CallGuardInterceptor;
import io.github.kosamatyas.callguard.spring.ReportCollector;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

// 14: instrumentation off means no CallGuard beans at all, and the application is unaffected
abstract class DisabledSupport extends ShopTestSupport {

    @Autowired ApplicationContext context;

    @Test
    void nothingIsRegisteredAndTheAppStillWorks() {
        assertThat(call("/scenario/same-method")).isEqualTo("ok");
        assertThat(context.getBeanNamesForType(ReportCollector.class)).isEmpty();
        assertThat(context.getBeanNamesForType(CallGuardInterceptor.class)).isEmpty();
    }
}
