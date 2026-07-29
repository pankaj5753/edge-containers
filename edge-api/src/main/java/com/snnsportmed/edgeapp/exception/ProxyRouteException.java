package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class ProxyRouteException extends BaseException {

    public ProxyRouteException(String message) {
        super(message, HttpStatus.FORBIDDEN, "PROXY_ROUTE_NOT_ALLOWED");
    }
}
