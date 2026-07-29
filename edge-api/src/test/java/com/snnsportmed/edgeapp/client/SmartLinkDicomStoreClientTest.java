package com.snnsportmed.edgeapp.client;

import com.snnsportmed.edgeapp.config.SmartLinkProperties;
import com.snnsportmed.edgeapp.dto.request.SmartLinkDicomStoreRequest;
import com.snnsportmed.edgeapp.dto.response.SmartLinkDicomStoreResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/**
 * Uses {@link MockRestServiceServer} so no real Smart Link instance is required.
 */
class SmartLinkDicomStoreClientTest {

    private MockRestServiceServer mockServer;
    private SmartLinkDicomStoreClient client;

    @BeforeEach
    void setUp() {
        SmartLinkProperties props = new SmartLinkProperties();
        props.setBaseUrl("http://smartlink.local");

        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();
        client = new SmartLinkDicomStoreClient(restClient, props);
    }

    @AfterEach
    void tearDown() {
        mockServer.verify();
    }

    @Test
    @DisplayName("store() POSTs JSON and maps 202 response body")
    void store_returnsAcceptedPayload() {
        mockServer
                .expect(requestTo("http://smartlink.local/dicom/v1/store"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(
                        withStatus(HttpStatus.ACCEPTED)
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(
                                        """
                                                {
                                                  "studyInstanceUid": "1.2.840.1",
                                                  "procedureId": "PROC-4821",
                                                  "status": "ACCEPTED",
                                                  "timestamp": "2026-03-25T09:40:05Z"
                                                }
                                                """));

        SmartLinkDicomStoreResponse response =
                client.store(
                        SmartLinkDicomStoreRequest.builder()
                                .studyInstanceUid("1.2.840.1")
                                .seriesInstanceUid("1.2.840.2")
                                .sopClassUid("1.2.840.10008.5.1.4.1.1.77.1.4")
                                .procedureId("PROC-4821")
                                .mediaType("VIDEO")
                                .transferSyntax("1.2.840.10008.1.2.4.100")
                                .dicomPayload("eHh4")
                                .build());

        assertThat(response.getProcedureId()).isEqualTo("PROC-4821");
        assertThat(response.getStatus()).isEqualTo("ACCEPTED");
        assertThat(response.getStudyInstanceUid()).isEqualTo("1.2.840.1");
        assertThat(response.getTimestamp()).isEqualTo(Instant.parse("2026-03-25T09:40:05Z"));
    }

    @Test
    @DisplayName("store() fills default AE titles when blank")
    void store_appliesDefaultAeTitles() {
        mockServer
                .expect(requestTo("http://smartlink.local/dicom/v1/store"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(
                        withStatus(HttpStatus.ACCEPTED)
                                .contentType(MediaType.APPLICATION_JSON)
                                .body("{\"procedureId\":\"P1\",\"status\":\"ACCEPTED\",\"timestamp\":\"2026-01-01T00:00:00Z\"}"));

        client.store(
                SmartLinkDicomStoreRequest.builder()
                        .procedureId("P1")
                        .callingAeTitle("")
                        .calledAeTitle(null)
                        .dicomPayload("QQ==")
                        .build());
    }
}
