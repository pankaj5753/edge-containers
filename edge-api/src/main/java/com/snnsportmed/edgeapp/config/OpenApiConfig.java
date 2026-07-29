package com.snnsportmed.edgeapp.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String BEARER_AUTH_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI edgeOpenApi(
            @Value("${spring.application.name:edge-app}") String applicationName,
            @Value("${spring.application.version:0.0.1-SNAPSHOT}") String applicationVersion) {
        return new OpenAPI()
                .info(new Info()
                        .title("EDGE API")
                        .description("Smith+Nephew EDGE Application REST API documentation.")
                        .version(applicationVersion)
                        .contact(new Contact().name(applicationName)))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH_SCHEME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Cognito access token")));
    }
}
