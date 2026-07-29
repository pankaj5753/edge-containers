package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.request.DownloadPresignedUrlRequest;
import com.snnsportmed.edgeapp.dto.response.DownloadPresignedUrlResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface DownloadPresignedUrlService {

    DownloadPresignedUrlResponse requestPresignedUrl(
            DownloadPresignedUrlRequest request, HttpServletRequest httpRequest);
}
