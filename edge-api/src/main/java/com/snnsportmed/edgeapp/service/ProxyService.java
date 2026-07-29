package com.snnsportmed.edgeapp.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

public interface ProxyService {

    ResponseEntity<?> forward(
            String serviceName,
            String remainingPath,
            HttpMethod method,
            HttpServletRequest incomingRequest,
            byte[] requestBody
    );
}
