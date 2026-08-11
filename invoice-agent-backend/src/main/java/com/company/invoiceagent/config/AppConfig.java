package com.company.invoiceagent.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Provides shared HTTP client infrastructure beans for the application.
 */
@Configuration
public class AppConfig {
    /**
     * Builds a {@link RestClient.Builder} with connect and read timeouts derived from
     * {@link AiProperties}.
     *
     * @param ai AI configuration properties supplying the timeout value
     * @return a pre-configured {@code RestClient.Builder}
     */
    @Bean
    RestClient.Builder restClientBuilder(AiProperties ai) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(ai.getTimeout());
        factory.setReadTimeout(ai.getTimeout());
        return RestClient.builder().requestFactory(factory);
    }
}
