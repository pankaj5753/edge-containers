package com.snnsportmed.edgeapp.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconEntryRequest {

    @NotBlank
    private String patientMrn;

    @NotBlank
    private String firstName;

    @NotBlank
    private String lastName;

    @NotNull
    private LocalDate dob;

    @NotBlank
    private String procedureDesc;

    @NotBlank
    private String surgeon;

    @NotNull
    private Instant scheduledDate;

    private String matchedProcedureId;

    private String matchConfidence;

    @NotBlank
    private String reconStatus;
}
