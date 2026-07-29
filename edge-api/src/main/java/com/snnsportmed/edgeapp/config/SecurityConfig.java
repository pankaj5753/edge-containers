package com.snnsportmed.edgeapp.config;

import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import com.snnsportmed.edgeapp.security.JWTAuthenticationFailureHandler;
import com.snnsportmed.edgeapp.security.JWTAuthenticationSuccessLogger;
import com.snnsportmed.edgeapp.security.SkipAllPathsLoggingFilter;
import com.snnsportmed.edgeapp.service.JwtAuthenticationAuditService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@Profile("!test")
public class SecurityConfig {

    /** Permit-all patterns: {@link JwtAuthenticationConstants#PERMIT_ALL_PATH_PATTERNS}. */

    @Bean
    public SkipAllPathsLoggingFilter skipAllPathsLoggingFilter(
            JwtAuthenticationAuditService jwtAuthenticationAuditService) {
        return new SkipAllPathsLoggingFilter(
                jwtAuthenticationAuditService, JwtAuthenticationConstants.PERMIT_ALL_PATH_PATTERNS);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JWTAuthenticationFailureHandler jwtAuthenticationFailureHandler,
            SkipAllPathsLoggingFilter skipAllPathsLoggingFilter,
            JWTAuthenticationSuccessLogger jwtAuthenticationSuccessLogger
    ) throws Exception {

        http
            // Stateless API — no CSRF
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(skipAllPathsLoggingFilter, BearerTokenAuthenticationFilter.class)
            // Authorization rules
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(JwtAuthenticationConstants.PERMIT_ALL_PATH_PATTERNS.toArray(String[]::new))
                        .permitAll()
                .anyRequest().authenticated()
            )

            // OAuth2 Resource Server (JWT)
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationSuccessLogger))
                .authenticationEntryPoint(jwtAuthenticationFailureHandler)
            );

        return http.build();
    }
}