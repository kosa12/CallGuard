package com.example.shop.scenarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.shop.support.ShopTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

// 17: no embedded server; the request runs on the test thread through the same servlet filter
@SpringBootTest
@AutoConfigureMockMvc
class MockMvcTest extends ShopTestSupport {

    @Autowired MockMvc mvc;

    @Test
    void duplicatesAreDetectedThroughMockMvc() throws Exception {
        mvc.perform(get("/scenario/same-method")).andExpect(status().isOk());
        awaitFlows(1);
        assertThat(collector.violations()).hasSize(1);
        assertThat(collector.violations().get(0).flow().testName()).isEqualTo("MockMvcTest.duplicatesAreDetectedThroughMockMvc");
    }

    @Test
    void cleanFlowsAreNotFlaggedThroughMockMvc() throws Exception {
        mvc.perform(get("/scenario/ids")).andExpect(status().isOk());
        awaitFlows(1);
        assertThat(collector.violations()).isEmpty();
    }
}
