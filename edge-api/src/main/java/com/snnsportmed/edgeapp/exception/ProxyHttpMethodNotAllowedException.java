package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

public class ProxyHttpMethodNotAllowedException extends BaseException {

    public ProxyHttpMethodNotAllowedException(HttpMethod method) {
        super(
                "HTTP method not allowed: " + method.name(),
                HttpStatus.METHOD_NOT_ALLOWED,
                "PROXY_HTTP_METHOD_NOT_ALLOWED"
        );
    }
}
