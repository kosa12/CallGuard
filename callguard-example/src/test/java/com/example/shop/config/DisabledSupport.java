package com.example.shop.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.shop.support.ShopTestSupport;
import io.github.kosa12.callguard.spring.web.CallGuardInterceptor;
import io.github.kosa12.callguard.spring.report.ReportCollector;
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
