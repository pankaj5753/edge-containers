package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.controller.WorklistController;
import com.snnsportmed.edgeapp.dto.request.ReconWorklistRequest;
import com.snnsportmed.edgeapp.dto.response.ReconWorklistResponse;
import com.snnsportmed.edgeapp.exception.GlobalExceptionHandler;
import com.snnsportmed.edgeapp.service.WorklistService;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = WorklistController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@ImportAutoConfiguration(exclude = {
        OAuth2ResourceServerAutoConfiguration.class,
        SecurityAutoConfiguration.class
})
@Import(GlobalExceptionHandler.class)
@DisplayName("Worklist Controller Tests")
class WorklistControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private WorklistService worklistService;

    @MockBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("POST /api/worklist/recon - Should return 201 and body from service")
    void submitRecon_validRequest_returnsCreated() throws Exception {
        ReconWorklistResponse stubResponse = ReconWorklistResponse.builder()
                .reconId("RECON-20260325-001")
                .status("PERSISTED")
                .matchedCount(1)
                .unmatchedCount(1)
                .timestamp(Instant.parse("2026-03-25T07:45:12Z"))
                .build();

        when(worklistService.submitRecon(any(ReconWorklistRequest.class))).thenReturn(stubResponse);

        String body = """
                {
                  "reconEntries": [
                    {
                      "patientMrn": "MRN-90234",
                      "firstName": "John",
                      "lastName": "Doe",
                      "dob": "1962-05-14",
                      "procedureDesc": "Total knee arthroplasty",
                      "surgeon": "Dr. Smith",
                      "scheduledDate": "2026-03-25T08:00:00Z",
                      "matchedProcedureId": "PROC-4821",
                      "matchConfidence": "EXACT",
                      "reconStatus": "MATCHED"
                    },
                    {
                      "patientMrn": "MRN-11087",
                      "firstName": "Sarah",
                      "lastName": "Chen",
                      "dob": "1978-11-22",
                      "procedureDesc": "Partial knee - femoral resurfacing",
                      "surgeon": "Dr. Patel",
                      "scheduledDate": "2026-03-25T10:30:00Z",
                      "matchedProcedureId": null,
                      "matchConfidence": null,
                      "reconStatus": "UNMATCHED"
                    }
                  ]
                }
                """;

        mockMvc.perform(post("/api/worklist/recon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.reconId").value("RECON-20260325-001"))
                .andExpect(jsonPath("$.status").value("PERSISTED"))
                .andExpect(jsonPath("$.matchedCount").value(1))
                .andExpect(jsonPath("$.unmatchedCount").value(1))
                .andExpect(jsonPath("$.timestamp").value("2026-03-25T07:45:12Z"));

        verify(worklistService).submitRecon(any(ReconWorklistRequest.class));
    }

    @Test
    @DisplayName("POST /api/worklist/recon - Should return 400 when reconEntries is empty")
    void submitRecon_emptyEntries_returnsBadRequest() throws Exception {
        String body = "{\"reconEntries\":[]}";

        mockMvc.perform(post("/api/worklist/recon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("POST /api/worklist/recon - Should return 400 when required entry field missing")
    void submitRecon_missingRequiredField_returnsBadRequest() throws Exception {
        String body = """
                {
                  "reconEntries": [
                    {
                      "patientMrn": "",
                      "firstName": "John",
                      "lastName": "Doe",
                      "dob": "1962-05-14",
                      "procedureDesc": "Total knee arthroplasty",
                      "surgeon": "Dr. Smith",
                      "scheduledDate": "2026-03-25T08:00:00Z",
                      "reconStatus": "MATCHED"
                    }
                  ]
                }
                """;

        mockMvc.perform(post("/api/worklist/recon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("VALIDATION_ERROR"));
    }
}
