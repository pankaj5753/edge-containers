package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.snnsportmed.edgeapp.exception.BaseException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileUploadStorageSupportTest {

    private static final String TABLET = "tablet";

    @Test
    void resolveReceiveDirectory_mapsDeviceAndLocalPathUnderUploadsBase(@TempDir Path uploadsRoot) {
        String localPath =
                "/procedures/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/public/123456/2c6ce7fe-124a-59f7-ad67-18c73251e4f4/images/original/";

        Path receiveDir =
                FileUploadStorageSupport.resolveReceiveDirectory(
                        uploadsRoot.toAbsolutePath().normalize(), TABLET, localPath);

        assertThat(receiveDir)
                .isEqualTo(
                        uploadsRoot
                                .resolve("tablet")
                                .resolve(
                                        "procedures/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/public/123456/2c6ce7fe-124a-59f7-ad67-18c73251e4f4/images/original")
                                .normalize());
    }

    @Test
    void resolveReceiveDirectory_rejectsPathTraversal(@TempDir Path uploadsRoot) {
        assertThatThrownBy(
                        () ->
                                FileUploadStorageSupport.resolveReceiveDirectory(
                                        uploadsRoot, TABLET, "/procedures/../etc/passwd"))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue("errorCode", "UPLOAD_PATH_INVALID");
    }

    @Test
    void resolveReceiveDirectory_rejectsEmptyLocalPath(@TempDir Path uploadsRoot) {
        assertThatThrownBy(
                        () -> FileUploadStorageSupport.resolveReceiveDirectory(uploadsRoot, TABLET, "   "))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue("errorCode", "LOCAL_PATH_MISSING");
    }

    @Test
    void resolveReceiveDirectory_rejectsInvalidDeviceSegment(@TempDir Path uploadsRoot) {
        assertThatThrownBy(
                        () ->
                                FileUploadStorageSupport.resolveReceiveDirectory(
                                        uploadsRoot, "../tablet", "/procedures/foo/"))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue("errorCode", "UPLOAD_PATH_INVALID");
    }

    @Test
    void finalizeChunkedSuccess_sweepsAllChunkArtifactsIncludingExtras(@TempDir Path receiveDir) throws Exception {
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("chunk_1"), "a");
        Files.writeString(receiveDir.resolve("chunk_2"), "b");
        Files.writeString(receiveDir.resolve("chunk_6"), "extra");
        Files.writeString(receiveDir.resolve("chunk_2.part"), "partial");
        Files.writeString(receiveDir.resolve("final.mp4"), "assembled");

        int failures = FileUploadStorageSupport.finalizeChunkedSuccess(receiveDir, "upload-1");

        assertThat(failures).isZero();
        assertThat(Files.exists(receiveDir.resolve("chunk_1"))).isFalse();
        assertThat(Files.exists(receiveDir.resolve("chunk_2"))).isFalse();
        assertThat(Files.exists(receiveDir.resolve("chunk_6"))).isFalse();
        assertThat(Files.exists(receiveDir.resolve("chunk_2.part"))).isFalse();
        assertThat(Files.readString(receiveDir.resolve("final.mp4"))).isEqualTo("assembled");
    }

    @Test
    void sweepChunkArtifactsForRedo_removesAllChunksAndParts(@TempDir Path receiveDir) throws Exception {
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("chunk_1"), "a");
        Files.writeString(receiveDir.resolve("chunk_99"), "orphan");
        Files.writeString(receiveDir.resolve("orphan.part"), "partial");
        Files.writeString(receiveDir.resolve("final.mp4"), "keep");

        FileUploadStorageSupport.sweepChunkArtifactsForRedo(receiveDir, "test-upload");

        assertThat(Files.exists(receiveDir.resolve("chunk_1"))).isFalse();
        assertThat(Files.exists(receiveDir.resolve("chunk_99"))).isFalse();
        assertThat(Files.exists(receiveDir.resolve("orphan.part"))).isFalse();
        assertThat(Files.readString(receiveDir.resolve("final.mp4"))).isEqualTo("keep");
    }

    @Test
    void cleanupFailedSingleReceive_removesTempAndFinalOnFailure(@TempDir Path receiveDir) throws Exception {
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("clip.mp4.part"), "temp");
        Files.writeString(receiveDir.resolve("clip.mp4"), "final");

        FileUploadStorageSupport.cleanupFailedSingleReceive(receiveDir, "clip.mp4", true, "test-upload");

        assertThat(Files.exists(receiveDir.resolve("clip.mp4.part"))).isFalse();
        assertThat(Files.exists(receiveDir.resolve("clip.mp4"))).isFalse();
    }

    @Test
    void cleanupFailedSingleReceive_beforeMove_deletesPartOnly(@TempDir Path receiveDir) throws Exception {
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("clip.mp4.part"), "temp");

        FileUploadStorageSupport.cleanupFailedSingleReceive(receiveDir, "clip.mp4", false, "test-upload");

        assertThat(Files.exists(receiveDir.resolve("clip.mp4.part"))).isFalse();
    }
}
