package com.snnsportmed.edgeapp.dto.response;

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
public class ProcedureDetailResponse {

    private String procedureId;
    private String patientMrn;
    private String firstName;
    private String lastName;
    private LocalDate dob;
    private String procedureDesc;
    private String surgeon;
    private Instant scheduledDate;
    private String laterality;
    private String status;
}
