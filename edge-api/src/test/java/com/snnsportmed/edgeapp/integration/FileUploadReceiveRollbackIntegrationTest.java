package com.snnsportmed.edgeapp.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.AuditLogRepository;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.FileUploadReceiveSingleService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
@ActiveProfiles("test")
@ImportAutoConfiguration(
        exclude = {
            SecurityAutoConfiguration.class,
            OAuth2ResourceServerAutoConfiguration.class,
            ManagementWebSecurityAutoConfiguration.class
        })
@ComponentScan(
        excludeFilters =
                @ComponentScan.Filter(
                        type = FilterType.ASSIGNABLE_TYPE,
                        classes = com.snnsportmed.edgeapp.config.SecurityConfig.class))
class FileUploadReceiveRollbackIntegrationTest {

    @TempDir
    static Path uploadsRoot;

    @DynamicPropertySource
    static void edgeUploadsPath(DynamicPropertyRegistry registry) {
        registry.add("EDGE_UPLOADS_PATH", () -> uploadsRoot.toAbsolutePath().toString().replace('\\', '/'));
    }

    @Autowired
    private FileUploadReceiveSingleService fileUploadReceiveSingleService;

    @Autowired
    private FileUploadRepository fileUploadRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Test
    void receiveSingleUpload_sizeMismatch_setsFailedAndWritesAudit() {
        String uploadId = UUID.randomUUID().toString();

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("small.bin");
        row.setFiletype("image");
        row.setFilesizebytes(999L);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath("/procedures/" + uploadId + "/public/100/test-key/images/original/");
        fileUploadRepository.saveAndFlush(row);

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer integration-test-token");
        httpRequest.setContent("ab".getBytes(StandardCharsets.UTF_8));
        httpRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        assertThatThrownBy(() -> fileUploadReceiveSingleService.receiveSingleUpload(uploadId, httpRequest))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue("errorCode", FileUploadConstants.ERROR_CODE_SIZE_MISMATCH);

        FileUpload reloaded = fileUploadRepository.findByUploadid(uploadId).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());

        boolean hasFailedAudit =
                auditLogRepository.findAll().stream()
                        .anyMatch(
                                a ->
                                        a.getEventtype() == 8
                                                && a.getMessage() != null
                                                && a.getMessage().contains(uploadId)
                                                && a.getMessage().contains(FileUploadConstants.ERROR_CODE_SIZE_MISMATCH)
                                                && a.getMessage().contains("phase single_receive"));
        assertThat(hasFailedAudit).as("FILE_UPLOAD_FAILED audit row (event_type id 8)").isTrue();
    }

    @Test
    void receiveSingleUpload_afterTerminalFailure_secondPutReturnsNotEligible() {
        String uploadId = UUID.randomUUID().toString();

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("small.bin");
        row.setFiletype("image");
        row.setFilesizebytes(999L);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath("/procedures/" + uploadId + "/public/100/test-key/images/original/");
        fileUploadRepository.saveAndFlush(row);

        MockHttpServletRequest firstRequest = new MockHttpServletRequest();
        firstRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer integration-test-token");
        firstRequest.setContent("ab".getBytes(StandardCharsets.UTF_8));
        firstRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        assertThatThrownBy(() -> fileUploadReceiveSingleService.receiveSingleUpload(uploadId, firstRequest))
                .isInstanceOf(BaseException.class);

        assertThat(fileUploadRepository.findByUploadid(uploadId).orElseThrow().getStatus())
                .isEqualTo(FileUploadStatus.FAILED.asDb());

        MockHttpServletRequest secondRequest = new MockHttpServletRequest();
        secondRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer integration-test-token");
        secondRequest.setContent("ab".getBytes(StandardCharsets.UTF_8));
        secondRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        assertThatThrownBy(() -> fileUploadReceiveSingleService.receiveSingleUpload(uploadId, secondRequest))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS);
    }
}
