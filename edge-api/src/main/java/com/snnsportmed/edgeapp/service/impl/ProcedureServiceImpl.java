package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.dto.response.ProcedureDetailResponse;
import com.snnsportmed.edgeapp.dto.response.ProcedureListItemResponse;
import com.snnsportmed.edgeapp.dto.response.ProceduresListResponse;
import com.snnsportmed.edgeapp.exception.ResourceNotFoundException;
import com.snnsportmed.edgeapp.service.ProcedureService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class ProcedureServiceImpl implements ProcedureService {

    private static final String STATUS_PENDING_RECON = "PENDING_RECON";

    private final Map<String, ProcedureDetailResponse> procedureById = Map.of(
            "PROC-4821", ProcedureDetailResponse.builder()
                    .procedureId("PROC-4821")
                    .patientMrn("MRN-90234")
                    .firstName("John")
                    .lastName("Doe")
                    .dob(LocalDate.of(1962, 5, 14))
                    .procedureDesc("Femur & Tibia")
                    .surgeon("Dr. Smith")
                    .scheduledDate(Instant.parse("2026-03-25T08:00:00Z"))
                    .laterality("LEFT")
                    .status(STATUS_PENDING_RECON)
                    .build(),
            "PROC-4835", ProcedureDetailResponse.builder()
                    .procedureId("PROC-4835")
                    .patientMrn("MRN-11087")
                    .firstName("Sarah")
                    .lastName("Chen")
                    .dob(LocalDate.of(1978, 11, 22))
                    .procedureDesc("Partial knee - femoral resurfacing")
                    .surgeon("Dr. Patel")
                    .scheduledDate(Instant.parse("2026-03-25T10:30:00Z"))
                    .laterality("RIGHT")
                    .status(STATUS_PENDING_RECON)
                    .build()
    );

    @Override
    public ProceduresListResponse listProcedures(String status) {
        List<ProcedureListItemResponse> items = procedureById.values().stream()
                .filter(p -> status == null || status.isBlank() || status.equals(p.getStatus()))
                .map(this::toListItem)
                .toList();
        return ProceduresListResponse.builder().procedures(items).build();
    }

    @Override
    public ProcedureDetailResponse getProcedure(String procedureId) {
        ProcedureDetailResponse procedure = procedureById.get(procedureId);
        if (procedure == null) {
            log.debug("Procedure not found: {}", procedureId);
            throw new ResourceNotFoundException("Procedure not found: " + procedureId);
        }
        return procedure;
    }

    private ProcedureListItemResponse toListItem(ProcedureDetailResponse detail) {
        return ProcedureListItemResponse.builder()
                .procedureId(detail.getProcedureId())
                .patientMrn(detail.getPatientMrn())
                .firstName(detail.getFirstName())
                .lastName(detail.getLastName())
                .dob(detail.getDob())
                .procedureDesc(detail.getProcedureDesc())
                .surgeon(detail.getSurgeon())
                .scheduledDate(detail.getScheduledDate())
                .laterality(detail.getLaterality())
                .build();
    }
}
