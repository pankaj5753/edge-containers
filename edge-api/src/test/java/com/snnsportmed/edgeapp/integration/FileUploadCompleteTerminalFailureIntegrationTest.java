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
import com.snnsportmed.edgeapp.service.FileUploadCompleteService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
import org.springframework.http.HttpStatus;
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
class FileUploadCompleteTerminalFailureIntegrationTest {

    @TempDir
    static Path uploadsRoot;

    @DynamicPropertySource
    static void edgeUploadsPath(DynamicPropertyRegistry registry) {
        registry.add("EDGE_UPLOADS_PATH", () -> uploadsRoot.toAbsolutePath().toString().replace('\\', '/'));
    }

    @Autowired
    private FileUploadCompleteService fileUploadCompleteService;

    @Autowired
    private FileUploadRepository fileUploadRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Test
    void completeUpload_hashMismatch_marksFailedAndWritesAudit() throws Exception {
        String uploadId = UUID.randomUUID().toString();
        byte[] chunk = "data".getBytes(StandardCharsets.UTF_8);
        String wrongHash = "sha256:" + "a".repeat(64);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("clip.mp4");
        row.setFiletype("video");
        row.setFilesizebytes((long) chunk.length);
        row.setContentHash(wrongHash);
        row.setUploadstrategy(FileUploadStrategy.CHUNKED.name());
        row.setStatus(FileUploadStatus.RECEIVED.asDb());
        row.setTotalchunks(1);
        row.setReceivedchunks(1);
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath("/procedures/" + uploadId + "/public/100/test-key/videos/original/");
        fileUploadRepository.saveAndFlush(row);

        Path dir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve("procedures")
                        .resolve(uploadId)
                        .resolve("public")
                        .resolve("100")
                        .resolve("test-key")
                        .resolve("videos")
                        .resolve("original");
        Files.createDirectories(dir);
        Files.write(dir.resolve("chunk_1"), chunk);

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer integration-test-token");

        assertThatThrownBy(() -> fileUploadCompleteService.completeUpload(uploadId, httpRequest))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_HASH_MISMATCH);
                            assertThat(be.isRetry()).isFalse();
                            assertThat(be.getUploadStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
                        });

        FileUpload reloaded = fileUploadRepository.findByUploadid(uploadId).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());

        boolean hasFailedAudit =
                auditLogRepository.findAll().stream()
                        .anyMatch(
                                a ->
                                        a.getEventtype() == 8
                                                && a.getMessage() != null
                                                && a.getMessage().contains(uploadId)
                                                && a.getMessage().contains("phase complete")
                                                && a.getMessage()
                                                        .contains(FileUploadConstants.ERROR_CODE_HASH_MISMATCH));
        assertThat(hasFailedAudit).as("FILE_UPLOAD_FAILED audit with phase=complete").isTrue();
    }
}
