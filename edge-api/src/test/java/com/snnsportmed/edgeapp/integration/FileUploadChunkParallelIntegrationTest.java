package com.snnsportmed.edgeapp.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.FileUploadReceiveChunkService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
class FileUploadChunkParallelIntegrationTest {

    private static final int PARALLEL_CHUNK_COUNT = 9;
    private static final int CHUNK_SIZE_BYTES = 256;

    @TempDir
    static Path uploadsRoot;

    @DynamicPropertySource
    static void edgeUploadsPath(DynamicPropertyRegistry registry) {
        registry.add("EDGE_UPLOADS_PATH", () -> uploadsRoot.toAbsolutePath().toString().replace('\\', '/'));
    }

    @Autowired
    private FileUploadReceiveChunkService fileUploadReceiveChunkService;

    @Autowired
    private FileUploadRepository fileUploadRepository;

    @Test
    void parallelChunkUploads_setsReceivedChunksAndStatus() throws Exception {
        String uploadId = UUID.randomUUID().toString();
        long fileSizeBytes = (long) PARALLEL_CHUNK_COUNT * CHUNK_SIZE_BYTES;

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("parallel.bin");
        row.setFiletype("log");
        row.setFilesizebytes(fileSizeBytes);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.CHUNKED.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setTotalchunks(PARALLEL_CHUNK_COUNT);
        row.setReceivedchunks(0);
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath("/procedures/" + uploadId + "/public/100/key/chunk_parallel/");
        fileUploadRepository.saveAndFlush(row);

        try (ExecutorService pool = Executors.newFixedThreadPool(PARALLEL_CHUNK_COUNT)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int chunkNumber = 1; chunkNumber <= PARALLEL_CHUNK_COUNT; chunkNumber++) {
                final int n = chunkNumber;
                futures.add(
                        pool.submit(
                                () -> {
                                    byte[] body = new byte[CHUNK_SIZE_BYTES];
                                    java.util.Arrays.fill(body, (byte) n);

                                    MockHttpServletRequest req = new MockHttpServletRequest();
                                    req.addHeader(
                                            FileUploadConstants.AUTHORIZATION_HEADER,
                                            "Bearer integration-test-token");
                                    req.setContent(body);
                                    req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

                                    fileUploadReceiveChunkService.receiveChunk(uploadId, n, req);
                                }));
            }
            for (Future<?> future : futures) {
                future.get();
            }
        }

        FileUpload reloaded = fileUploadRepository.findByUploadid(uploadId).orElseThrow();
        assertThat(reloaded.getReceivedchunks()).isEqualTo(PARALLEL_CHUNK_COUNT);
        assertThat(reloaded.getStatus()).isEqualTo(FileUploadStatus.RECEIVED.asDb());

        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve("procedures")
                        .resolve(uploadId)
                        .resolve("public")
                        .resolve("100")
                        .resolve("key")
                        .resolve("chunk_parallel");
        try (var stream = Files.list(receiveDir)) {
            long chunkFiles =
                    stream.filter(p -> p.getFileName().toString().startsWith("chunk_"))
                            .filter(p -> !p.getFileName().toString().endsWith(".part"))
                            .count();
            assertThat(chunkFiles).isEqualTo(PARALLEL_CHUNK_COUNT);
        }
    }
}
