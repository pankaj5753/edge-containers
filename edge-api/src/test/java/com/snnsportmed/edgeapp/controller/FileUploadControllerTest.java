package com.snnsportmed.edgeapp.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.FileUploadCompleteResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadChunkReceivedResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadSinglePutResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadStatusResponse;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.exception.GlobalExceptionHandler;
import com.snnsportmed.edgeapp.service.FileUploadCompleteService;
import com.snnsportmed.edgeapp.service.FileUploadInitiateService;
import com.snnsportmed.edgeapp.service.FileUploadReceiveChunkService;
import com.snnsportmed.edgeapp.service.FileUploadReceiveSingleService;
import com.snnsportmed.edgeapp.service.FileUploadStatusQueryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(FileUploadController.class)
@Import(GlobalExceptionHandler.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@ImportAutoConfiguration(exclude = {
        OAuth2ResourceServerAutoConfiguration.class,
        SecurityAutoConfiguration.class
})
@DisplayName("File upload HTTP tests")
@SuppressWarnings("unused") // MockBeans satisfy WebMvc slice context without direct test references
class FileUploadControllerTest {

    private Level globalExceptionHandlerPreviousLevel;

    private static final String VALID_CONTENT_HASH =
            "sha256:"
                    + "a".repeat(16)
                    + "b".repeat(16)
                    + "c".repeat(16)
                    + "d".repeat(16);

    /**
     * UTF-8 bytes for {@code not-json-at-all} — built without a string literal so IDEs do not apply JSON injection
     * inspection to intentional non-JSON request bodies.
     */
    private static final byte[] MALFORMED_JSON_BODY_UTF8 =
            new byte[] {
                'n', 'o', 't', '-', 'j', 's', 'o', 'n', '-', 'a', 't', '-', 'a', 'l', 'l'
            };

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FileUploadInitiateService fileUploadInitiateService;

    @MockBean
    private FileUploadReceiveSingleService fileUploadReceiveSingleService;

    @MockBean
    private FileUploadReceiveChunkService fileUploadReceiveChunkService;

    @MockBean
    private FileUploadCompleteService fileUploadCompleteService;

    @MockBean
    private FileUploadStatusQueryService fileUploadStatusQueryService;

    @MockBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void suppressGlobalExceptionHandlerWarnWhileTestingExpectedErrors() {
        Logger log = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        globalExceptionHandlerPreviousLevel = log.getLevel();
        log.setLevel(Level.ERROR);
    }

    @AfterEach
    void restoreGlobalExceptionHandlerLogLevel() {
        Logger log = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        log.setLevel(globalExceptionHandlerPreviousLevel);
    }

    @Test
    @DisplayName("POST /initiate returns 400 when file_size_bytes JSON integer overflows long")
    void initiateUpload_fileSizeBytesOverflowsLong_returns400() throws Exception {
        String body =
                "{"
                        + "\"procedure_id\":100,"
                        + "\"file_type\":\"video\","
                        + "\"file_name\":\"clip.mp4\","
                        + "\"file_size_bytes\":92234232343243242343242422,"
                        + "\"content_hash\":\""
                        + VALID_CONTENT_HASH
                        + "\","
                        + "\"target_file_path\":\"/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/videos/original/\","
                        + "\"initiated_by\":\"tablet\""
                        + "}";

        mockMvc.perform(post("/api/uploads/initiate").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error_code").value("FILE_SIZE_BYTES_NUMERIC_RANGE"))
                .andExpect(jsonPath("$.message").value(FileUploadConstants.MSG_FILE_SIZE_BYTES_NUMERIC_RANGE));
    }

    @Test
    @DisplayName("POST /initiate returns 400 BAD_REQUEST_BODY for malformed JSON")
    void initiateUpload_malformedJson_returns400() throws Exception {
        mockMvc.perform(
                        post("/api/uploads/initiate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(MALFORMED_JSON_BODY_UTF8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error_code").value("BAD_REQUEST_BODY"));
    }

    @Test
    @DisplayName("PUT /{upload_id} returns 415 when Content-Type is not application/octet-stream")
    void receiveUpload_put_wrongContentType_returns415() throws Exception {
        String uploadId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

        mockMvc.perform(
                        put("/api/uploads/" + uploadId)
                                .header(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"x\":1}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.error_code").value(FileUploadConstants.ERROR_CODE_UNSUPPORTED_MEDIA_TYPE))
                .andExpect(jsonPath("$.message").value(FileUploadConstants.messageUnsupportedMediaType()));
    }

    @Test
    @DisplayName("PUT chunk returns 415 when Content-Type is not application/octet-stream")
    void receiveChunk_put_wrongContentType_returns415() throws Exception {
        String uploadId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

        mockMvc.perform(
                        put("/api/uploads/" + uploadId + "/chunks/1")
                                .header(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token")
                                .accept(MediaType.APPLICATION_OCTET_STREAM)
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("bytes"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.error_code").value(FileUploadConstants.ERROR_CODE_UNSUPPORTED_MEDIA_TYPE))
                .andExpect(jsonPath("$.message").value(FileUploadConstants.messageUnsupportedMediaType()));
    }

    @Test
    @DisplayName("PUT /{upload_id} returns 200 when receive service succeeds")
    void receiveUpload_put_returns200() throws Exception {
        String uploadId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
        byte[] body = new byte[] {1, 2, 3};

        when(fileUploadReceiveSingleService.receiveSingleUpload(eq(uploadId), any()))
                .thenReturn(
                        FileUploadSinglePutResponse.builder()
                                .uploadId(uploadId)
                                .status("completed")
                                .fileName("clip.mp4")
                                .fileSizeBytes(body.length)
                                .hashVerified(false)
                                .message(FileUploadConstants.MSG_SUCCESS_SINGLE_STORED_CLOUD_TRANSFER)
                                .build());

        mockMvc.perform(
                        put("/api/uploads/" + uploadId)
                                .header(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token")
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.upload_id").value(uploadId))
                .andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.file_name").value("clip.mp4"))
                .andExpect(jsonPath("$.file_size_bytes").value(body.length));
    }

    @Test
    @DisplayName("PUT /{upload_id} returns 404 StructuredAuthErrorResponse when upload unknown")
    void receiveUpload_put_unknownUpload_returns404() throws Exception {
        String uploadId = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff";

        when(fileUploadReceiveSingleService.receiveSingleUpload(eq(uploadId), any()))
                .thenThrow(
                        new BaseException(
                                "Unknown upload_id",
                                HttpStatus.NOT_FOUND,
                                FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND,
                                true,
                                false));

        mockMvc.perform(
                        put("/api/uploads/" + uploadId)
                                .header(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token")
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .content(new byte[0]))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.error_code").value(FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    @DisplayName("PUT /{upload_id}/chunks/{n} returns 200 when chunk service succeeds")
    void receiveChunk_put_returns200() throws Exception {
        String uploadId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
        byte[] body = new byte[] {1, 2, 3};

        when(fileUploadReceiveChunkService.receiveChunk(eq(uploadId), eq(7), any()))
                .thenReturn(
                        FileUploadChunkReceivedResponse.builder()
                                .uploadId(uploadId)
                                .chunkNumber(7)
                                .chunksReceived(7)
                                .totalChunks(50)
                                .status("receiving")
                                .build());

        mockMvc.perform(
                        put("/api/uploads/" + uploadId + "/chunks/7")
                                .header(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token")
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.upload_id").value(uploadId))
                .andExpect(jsonPath("$.chunk_number").value(7))
                .andExpect(jsonPath("$.chunks_received").value(7))
                .andExpect(jsonPath("$.total_chunks").value(50))
                .andExpect(jsonPath("$.status").value("receiving"));
    }

    @Test
    @DisplayName("GET /{upload_id}/status returns 200 when query service succeeds")
    void getStatus_returns200() throws Exception {
        String uploadId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

        when(fileUploadStatusQueryService.getStatus(eq(uploadId), any()))
                .thenReturn(
                        FileUploadStatusResponse.builder()
                                .uploadId(uploadId)
                                .status("receiving")
                                .fileName("clip.mp4")
                                .procedureId("100")
                                .strategy("chunked")
                                .chunksReceived(3)
                                .totalChunks(10)
                                .chunkListReceived(List.of(1, 2, 3))
                                .build());

        mockMvc.perform(
                        get("/api/uploads/" + uploadId + "/status")
                                .header(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.upload_id").value(uploadId))
                .andExpect(jsonPath("$.status").value("receiving"))
                .andExpect(jsonPath("$.file_name").value("clip.mp4"))
                .andExpect(jsonPath("$.procedure_id").value("100"))
                .andExpect(jsonPath("$.strategy").value("chunked"))
                .andExpect(jsonPath("$.chunks_received").value(3))
                .andExpect(jsonPath("$.total_chunks").value(10))
                .andExpect(jsonPath("$.chunk_list_received", hasSize(3)));
    }

    @Test
    @DisplayName("GET /{upload_id}/status returns 404 when upload unknown")
    void getStatus_unknownUpload_returns404() throws Exception {
        String uploadId = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff";

        when(fileUploadStatusQueryService.getStatus(eq(uploadId), any()))
                .thenThrow(
                        new BaseException(
                                FileUploadConstants.messageUploadNotFound(),
                                HttpStatus.NOT_FOUND,
                                FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND,
                                true,
                                false));

        mockMvc.perform(
                        get("/api/uploads/" + uploadId + "/status")
                                .header(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.error_code").value(FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND))
                .andExpect(jsonPath("$.message").value(FileUploadConstants.messageUploadNotFound()))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    @DisplayName("PUT chunk returns 400 INVALID_CHUNK_NUMBER when service throws")
    void receiveChunk_invalidChunk_returns400() throws Exception {
        String uploadId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

        when(fileUploadReceiveChunkService.receiveChunk(eq(uploadId), eq(55), any()))
                .thenThrow(
                        new BaseException(
                                FileUploadConstants.messageInvalidChunkNumber(55, 50),
                                HttpStatus.BAD_REQUEST,
                                FileUploadConstants.ERROR_CODE_INVALID_CHUNK_NUMBER,
                                true,
                                false));

        mockMvc.perform(
                        put("/api/uploads/" + uploadId + "/chunks/55")
                                .header(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token")
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .content(new byte[] {1}))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.error_code").value(FileUploadConstants.ERROR_CODE_INVALID_CHUNK_NUMBER))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    @DisplayName("POST /{upload_id}/complete returns 200 with transfer_pending body")
    void completeUpload_returns200() throws Exception {
        String uploadId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

        when(fileUploadCompleteService.completeUpload(eq(uploadId), any()))
                .thenReturn(
                        FileUploadCompleteResponse.builder()
                                .uploadId(uploadId)
                                .status("transfer_pending")
                                .fileName("procedure_video.mp4")
                                .fileSizeBytes(100L)
                                .hashVerified(true)
                                .totalChunksAssembled(10)
                                .message(FileUploadConstants.MSG_SUCCESS_SINGLE_STORED_CLOUD_TRANSFER)
                                .build());

        mockMvc.perform(
                        post("/api/uploads/" + uploadId + "/complete")
                                .header(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.upload_id").value(uploadId))
                .andExpect(jsonPath("$.status").value("transfer_pending"))
                .andExpect(jsonPath("$.hash_verified").value(true))
                .andExpect(jsonPath("$.total_chunks_assembled").value(10));
    }
}
