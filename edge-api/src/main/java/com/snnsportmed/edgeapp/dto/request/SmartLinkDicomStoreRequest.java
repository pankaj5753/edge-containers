package com.snnsportmed.edgeapp.dto.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for Smart Link POST /dicom/v1/store.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SmartLinkDicomStoreRequest {

    private String callingAeTitle;

    private String calledAeTitle;

    private String studyInstanceUid;

    private String seriesInstanceUid;

    private String sopClassUid;

    @NotBlank
    private String procedureId;

    private String mediaType;

    private String transferSyntax;

    @NotBlank
    private String dicomPayload;
}
