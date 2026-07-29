package com.snnsportmed.edgeapp.client;

import com.snnsportmed.edgeapp.config.SmartLinkProperties;
import com.snnsportmed.edgeapp.dto.request.SmartLinkDicomStoreRequest;
import com.snnsportmed.edgeapp.dto.response.SmartLinkDicomStoreResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Objects;

/**
 * Stub client for Smart Link {@code POST /dicom/v1/store} (expects HTTP 202 and JSON body).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SmartLinkDicomStoreClient {

    private static final String STORE_PATH = "/dicom/v1/store";

    private final RestClient smartLinkRestClient;
    private final SmartLinkProperties smartLinkProperties;

    public SmartLinkDicomStoreResponse store(SmartLinkDicomStoreRequest request) {
        SmartLinkDicomStoreRequest body = enrichDefaults(request);
        log.debug(
                "Smart Link store: procedureId={}, studyInstanceUid={}, callingAe={}, calledAe={}",
                body.getProcedureId(),
                body.getStudyInstanceUid(),
                body.getCallingAeTitle(),
                body.getCalledAeTitle());

        ResponseEntity<SmartLinkDicomStoreResponse> response = smartLinkRestClient
                .post()
                .uri(STORE_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toEntity(SmartLinkDicomStoreResponse.class);

        if (!response.getStatusCode().equals(HttpStatus.ACCEPTED)) {
            throw new IllegalStateException(
                    "Smart Link store expected 202 ACCEPTED but got " + response.getStatusCode());
        }
        return Objects.requireNonNull(response.getBody(), "Smart Link store returned empty body");
    }

    private SmartLinkDicomStoreRequest enrichDefaults(SmartLinkDicomStoreRequest request) {
        return request.toBuilder()
                .callingAeTitle(defaultString(
                        request.getCallingAeTitle(), smartLinkProperties.getDefaultCallingAeTitle()))
                .calledAeTitle(
                        defaultString(request.getCalledAeTitle(), smartLinkProperties.getDefaultCalledAeTitle()))
                .build();
    }

    private static String defaultString(String value, String fallback) {
        return value != null && !value.isBlank() ? value : fallback;
    }
}
