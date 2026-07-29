package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class ProxyServiceNotFoundException extends BaseException {

    public ProxyServiceNotFoundException(String serviceName) {
        super("Unknown service: " + serviceName, HttpStatus.NOT_FOUND, "PROXY_SERVICE_NOT_FOUND");
    }
}
