package com.snnsportmed.edgeapp.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(SmartLinkProperties.class)
public class SmartLinkClientConfiguration {

    @Bean
    RestClient smartLinkRestClient(SmartLinkProperties smartLinkProperties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        int millis = Math.toIntExact(smartLinkProperties.getRequestTimeout().toMillis());
        factory.setConnectTimeout(millis);
        factory.setReadTimeout(millis);

        return RestClient.builder()
                .baseUrl(smartLinkProperties.getBaseUrl())
                .requestFactory(factory)
                .build();
    }
}
