package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.controller.ProcedureController;
import com.snnsportmed.edgeapp.dto.response.ProcedureDetailResponse;
import com.snnsportmed.edgeapp.dto.response.ProcedureListItemResponse;
import com.snnsportmed.edgeapp.dto.response.ProceduresListResponse;
import com.snnsportmed.edgeapp.exception.GlobalExceptionHandler;
import com.snnsportmed.edgeapp.exception.ResourceNotFoundException;
import com.snnsportmed.edgeapp.service.ProcedureService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ProcedureController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@ImportAutoConfiguration(exclude = {
        OAuth2ResourceServerAutoConfiguration.class,
        SecurityAutoConfiguration.class
})
@Import(GlobalExceptionHandler.class)
@DisplayName("Procedure Controller Tests")
class ProcedureControllerTest {

    private static final String PENDING_RECON = "PENDING_RECON";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ProcedureService procedureService;

    @MockBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("GET /api/procedures - Should return procedures when no status filter")
    void listProcedures_withoutStatus_returnsOk() throws Exception {
        ProceduresListResponse response = sampleListResponse();
        when(procedureService.listProcedures(isNull())).thenReturn(response);

        mockMvc.perform(get("/api/procedures").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.procedures", hasSize(2)))
                .andExpect(jsonPath("$.procedures[0].procedureId").value("PROC-4821"))
                .andExpect(jsonPath("$.procedures[0].patientMrn").value("MRN-90234"))
                .andExpect(jsonPath("$.procedures[0].firstName").value("John"))
                .andExpect(jsonPath("$.procedures[0].lastName").value("Doe"))
                .andExpect(jsonPath("$.procedures[0].dob").value("1962-05-14"))
                .andExpect(jsonPath("$.procedures[0].procedureDesc").value("Femur & Tibia"))
                .andExpect(jsonPath("$.procedures[0].surgeon").value("Dr. Smith"))
                .andExpect(jsonPath("$.procedures[0].scheduledDate").value("2026-03-25T08:00:00Z"))
                .andExpect(jsonPath("$.procedures[0].laterality").value("LEFT"))
                .andExpect(jsonPath("$.procedures[1].procedureId").value("PROC-4835"));
    }

    @Test
    @DisplayName("GET /api/procedures?status=PENDING_RECON - Should pass status to service")
    void listProcedures_withStatus_returnsOk() throws Exception {
        when(procedureService.listProcedures(eq("PENDING_RECON"))).thenReturn(sampleListResponse());

        mockMvc.perform(get("/api/procedures")
                        .param("status", PENDING_RECON)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.procedures", hasSize(2)));
    }

    @Test
    @DisplayName("GET /api/procedures/{procedureId} - Should return procedure detail with status")
    void getProcedure_knownId_returnsOk() throws Exception {
        ProcedureDetailResponse detail = sampleDetailResponse();
        when(procedureService.getProcedure("PROC-4821")).thenReturn(detail);

        mockMvc.perform(get("/api/procedures/PROC-4821").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.procedureId").value("PROC-4821"))
                .andExpect(jsonPath("$.patientMrn").value("MRN-90234"))
                .andExpect(jsonPath("$.status").value(PENDING_RECON))
                .andExpect(jsonPath("$.laterality").value("LEFT"));
    }

    @Test
    @DisplayName("GET /api/procedures/{procedureId} - Should return 404 when procedure missing")
    void getProcedure_unknownId_returnsNotFound() throws Exception {
        when(procedureService.getProcedure(eq("PROC-9999")))
                .thenThrow(new ResourceNotFoundException("Procedure not found: PROC-9999"));

        mockMvc.perform(get("/api/procedures/PROC-9999").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error_code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Procedure not found: PROC-9999"));
    }

    private static ProceduresListResponse sampleListResponse() {
        return ProceduresListResponse.builder()
                .procedures(List.of(
                        ProcedureListItemResponse.builder()
                                .procedureId("PROC-4821")
                                .patientMrn("MRN-90234")
                                .firstName("John")
                                .lastName("Doe")
                                .dob(LocalDate.of(1962, 5, 14))
                                .procedureDesc("Femur & Tibia")
                                .surgeon("Dr. Smith")
                                .scheduledDate(Instant.parse("2026-03-25T08:00:00Z"))
                                .laterality("LEFT")
                                .build(),
                        ProcedureListItemResponse.builder()
                                .procedureId("PROC-4835")
                                .patientMrn("MRN-11087")
                                .firstName("Sarah")
                                .lastName("Chen")
                                .dob(LocalDate.of(1978, 11, 22))
                                .procedureDesc("Partial knee - femoral resurfacing")
                                .surgeon("Dr. Patel")
                                .scheduledDate(Instant.parse("2026-03-25T10:30:00Z"))
                                .laterality("RIGHT")
                                .build()
                ))
                .build();
    }

    private static ProcedureDetailResponse sampleDetailResponse() {
        return ProcedureDetailResponse.builder()
                .procedureId("PROC-4821")
                .patientMrn("MRN-90234")
                .firstName("John")
                .lastName("Doe")
                .dob(LocalDate.of(1962, 5, 14))
                .procedureDesc("Femur & Tibia")
                .surgeon("Dr. Smith")
                .scheduledDate(Instant.parse("2026-03-25T08:00:00Z"))
                .laterality("LEFT")
                .status(PENDING_RECON)
                .build();
    }
}
