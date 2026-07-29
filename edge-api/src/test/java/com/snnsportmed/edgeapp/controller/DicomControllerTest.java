package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.client.SmartLinkDicomStoreClient;
import com.snnsportmed.edgeapp.dto.request.DicomStoreStatusRequest;
import com.snnsportmed.edgeapp.dto.request.SmartLinkDicomStoreRequest;
import com.snnsportmed.edgeapp.dto.response.DicomStoreStatusResponse;
import com.snnsportmed.edgeapp.dto.response.SmartLinkDicomStoreResponse;
import com.snnsportmed.edgeapp.exception.GlobalExceptionHandler;
import com.snnsportmed.edgeapp.service.DicomStoreStatusService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = DicomController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@ImportAutoConfiguration(exclude = {
        OAuth2ResourceServerAutoConfiguration.class,
        SecurityAutoConfiguration.class
})
@Import(GlobalExceptionHandler.class)
@DisplayName("DICOM Controller Tests")
class DicomControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DicomStoreStatusService dicomStoreStatusService;

    @MockBean
    private SmartLinkDicomStoreClient smartLinkDicomStoreClient;

    @MockBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("POST /api/dicom/store - Should return 202 and Smart Link body")
    void store_validRequest_returnsAccepted() throws Exception {
        when(smartLinkDicomStoreClient.store(any(SmartLinkDicomStoreRequest.class)))
                .thenReturn(
                        SmartLinkDicomStoreResponse.builder()
                                .procedureId("PROC-1")
                                .studyInstanceUid("1.2.3")
                                .status("ACCEPTED")
                                .timestamp(Instant.parse("2026-03-25T09:40:05Z"))
                                .build());

        String body =
                """
                {
                  "procedureId": "PROC-1",
                  "dicomPayload": "QQ=="
                }
                """;

        mockMvc.perform(post("/api/dicom/store").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.procedureId").value("PROC-1"))
                .andExpect(jsonPath("$.studyInstanceUid").value("1.2.3"))
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        verify(smartLinkDicomStoreClient).store(any(SmartLinkDicomStoreRequest.class));
    }

    @Test
    @DisplayName("POST /api/dicom/store-status - Should return 200 and acknowledged true")
    void storeStatus_validRequest_returnsOk() throws Exception {
        String emrViewerUrl =
                "https://app.medplum.com/DocumentReference/01956f2a-8b3c-7def-9012-3456789abcde";
        when(dicomStoreStatusService.receiveStoreStatus(any(DicomStoreStatusRequest.class)))
                .thenReturn(DicomStoreStatusResponse.builder()
                        .acknowledged(true)
                        .emrViewerUrl(emrViewerUrl)
                        .build());

        String body = """
                {
                  "studyInstanceUid": "",
                  "procedureId": "PROC-4821",
                  "pacsStoreStatus": "SUCCESS",
                  "pacsAeTitle": "",
                  "emrLinkStatus": "SUCCESS",
                  "emrViewerUrl": "https://app.medplum.com/DocumentReference/01956f2a-8b3c-7def-9012-3456789abcde",
                  "emrDocumentReferenceId": "docref-78201",
                  "timestamp": "2026-03-25T09:42:18Z"
                }
                """;

        mockMvc.perform(post("/api/dicom/store-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.acknowledged").value(true))
                .andExpect(jsonPath("$.emrViewerUrl").value(emrViewerUrl));

        verify(dicomStoreStatusService).receiveStoreStatus(any(DicomStoreStatusRequest.class));
    }

    @Test
    @DisplayName("POST /api/dicom/store-status - Should return 400 when procedureId missing")
    void storeStatus_missingProcedureId_returnsBadRequest() throws Exception {
        String body = """
                {
                  "studyInstanceUid": "",
                  "pacsStoreStatus": "SUCCESS",
                  "pacsAeTitle": "",
                  "emrLinkStatus": "SUCCESS",
                  "timestamp": "2026-03-25T09:42:18Z"
                }
                """;

        mockMvc.perform(post("/api/dicom/store-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("VALIDATION_ERROR"));
    }
}
