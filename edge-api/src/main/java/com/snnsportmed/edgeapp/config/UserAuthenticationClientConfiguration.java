package com.snnsportmed.edgeapp.config;

import io.netty.channel.ChannelOption;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

@Configuration
@EnableConfigurationProperties({OktaProperties.class, EdgeProperties.class})
@RequiredArgsConstructor
public class UserAuthenticationClientConfiguration {

    private final OktaProperties oktaProperties;

    @Bean
    public WebClient oktaWebClient(WebClient.Builder webClientBuilder) {
        var timeout = oktaProperties.getRequestTimeout();
        int connectMs = (int) Math.min(timeout.toMillis(), Integer.MAX_VALUE);
        HttpClient reactorHttpClient = HttpClient.create()
                .responseTimeout(timeout)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectMs);

        return webClientBuilder
                .clientConnector(new ReactorClientHttpConnector(reactorHttpClient))
                .build();
    }
}
