package com.snnsportmed.edgeapp;

import java.net.InetAddress;
import java.net.UnknownHostException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.core.env.Environment;

@Slf4j
@SpringBootApplication
public class EdgeAppApplication {

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(EdgeAppApplication.class);
        Environment env = app.run(args).getEnvironment();
        logApplicationStartup(env);
    }

    private static void logApplicationStartup(Environment env) {
        String protocol = "true".equals(env.getProperty("server.ssl.enabled")) ? "https" : "http";
        String serverPort = env.getProperty("server.port", "8443");
        String contextPath = env.getProperty("server.servlet.context-path", "/");
        String hostAddress = "localhost";

        try {
            hostAddress = InetAddress.getLocalHost().getHostAddress();
        } catch (UnknownHostException e) {
            log.warn("Could not determine host address, using localhost");
        }

        log.info("""
            
            ----------------------------------------------------------
            Application '{}' is running!
            
            Local:      {}://localhost:{}{}
            External:   {}://{}:{}{}
            Profile(s): {}
            ----------------------------------------------------------
            """,
            env.getProperty("spring.application.name"),
            protocol, serverPort, contextPath,
            protocol, hostAddress, serverPort, contextPath,
            env.getActiveProfiles().length == 0 ? "default" : String.join(", ", env.getActiveProfiles())
        );
    }
}
