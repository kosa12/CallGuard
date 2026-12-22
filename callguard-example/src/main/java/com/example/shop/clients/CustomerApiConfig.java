package com.example.shop.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;
import org.springframework.web.service.registry.ImportHttpServices;

@Configuration(proxyBeanMethods = false)
@ImportHttpServices(group = "customers", types = CustomerApi.class)
class CustomerApiConfig {

    @Bean
    RestClientHttpServiceGroupConfigurer customerApiBaseUrl(@Value("${customer-service.url}") String url) {
        return groups -> groups.filterByName("customers").forEachClient((group, builder) -> builder.baseUrl(url));
    }
}
