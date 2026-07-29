package com.snnsportmed.edgeapp.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DicomStoreStatusRequest {

    private String studyInstanceUid;

    @NotBlank
    private String procedureId;

    @NotBlank
    private String pacsStoreStatus;

    private String pacsAeTitle;

    @NotBlank
    private String emrLinkStatus;

    private String emrViewerUrl;

    private String emrDocumentReferenceId;

    @NotNull
    private Instant timestamp;
}
