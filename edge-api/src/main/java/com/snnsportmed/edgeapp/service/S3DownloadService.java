package com.snnsportmed.edgeapp.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;

public interface S3DownloadService {

    ResponseEntity<?> downloadAndStream(String rawUrl, HttpServletRequest incomingRequest);
}
