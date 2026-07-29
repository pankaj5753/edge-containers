package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.snnsportmed.edgeapp.upload.FileUploadPurgeDirectoryResult;
import com.snnsportmed.edgeapp.upload.FileUploadPurgeRunIssues;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileUploadStorageSupportPurgeTest {

    @TempDir
    Path tempDir;

    @Test
    void purgeReceiveDirectoryArtifacts_deletesSinglePutFileAndEmptyDirectory() throws Exception {
        Path uploadsBase = tempDir.resolve("uploads");
        Path receiveDir = uploadsBase.resolve("tablet").resolve("procedures").resolve("u1").resolve("videos");
        Files.createDirectories(receiveDir);
        Path file = receiveDir.resolve("video.mp4");
        Files.writeString(file, "12345");

        FileUploadPurgeDirectoryResult result =
                FileUploadStorageSupport.purgeReceiveDirectoryArtifacts(
                        "u1", uploadsBase, receiveDir, false, null);

        assertThat(Files.exists(file)).isFalse();
        assertThat(Files.exists(receiveDir)).isFalse();
        assertThat(Files.exists(uploadsBase.resolve("tablet").resolve("procedures").resolve("u1")))
                .isFalse();
        assertThat(result.filesDeleted()).isEqualTo(1);
        assertThat(result.bytesReclaimed()).isEqualTo(5L);
        assertThat(result.noDeletesNeeded()).isFalse();
    }

    @Test
    void purgeReceiveDirectoryArtifacts_missingDirectory_marksNoDeletesNeeded() {
        Path uploadsBase = tempDir.resolve("uploads");
        Path receiveDir = uploadsBase.resolve("tablet").resolve("procedures").resolve("u2").resolve("videos");

        FileUploadPurgeDirectoryResult result =
                FileUploadStorageSupport.purgeReceiveDirectoryArtifacts(
                        "u2", uploadsBase, receiveDir, false, null);

        assertThat(result.noDeletesNeeded()).isTrue();
        assertThat(result.filesDeleted()).isZero();
        assertThat(result.errors()).isZero();
    }

    @Test
    void purgeReceiveDirectoryArtifacts_deletesUnexpectedFilesUnderUploadIdFolder() throws Exception {
        Path uploadsBase = tempDir.resolve("uploads");
        Path receiveDir = uploadsBase.resolve("tablet").resolve("procedures").resolve("u3").resolve("videos");
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("take.mp4"), "1");
        Files.writeString(receiveDir.resolve("leftover.txt"), "2");
        FileUploadPurgeRunIssues issues = new FileUploadPurgeRunIssues();

        FileUploadPurgeDirectoryResult result =
                FileUploadStorageSupport.purgeReceiveDirectoryArtifacts(
                        "u3", uploadsBase, receiveDir, false, issues);

        assertThat(Files.exists(uploadsBase.resolve("tablet").resolve("procedures").resolve("u3"))).isFalse();
        assertThat(result.filesDeleted()).isEqualTo(2);
        assertThat(issues.directoryNotEmpty()).isEmpty();
    }

    @Test
    void purgeReceiveDirectoryArtifacts_dryRun_countsWithoutDeleting() throws Exception {
        Path uploadsBase = tempDir.resolve("uploads");
        Path receiveDir = uploadsBase.resolve("tablet").resolve("procedures").resolve("u4").resolve("videos");
        Files.createDirectories(receiveDir);
        Path file = receiveDir.resolve("dry.mp4");
        Files.writeString(file, "12345");

        FileUploadPurgeDirectoryResult result =
                FileUploadStorageSupport.purgeReceiveDirectoryArtifacts(
                        "u4", uploadsBase, receiveDir, true, null);

        assertThat(Files.exists(file)).isTrue();
        assertThat(Files.isDirectory(receiveDir)).isTrue();
        assertThat(result.filesDeleted()).isEqualTo(1);
        assertThat(result.bytesReclaimed()).isEqualTo(5L);
    }

    @Test
    void purgeReceiveDirectoryArtifacts_missingPartFile_doesNotRecordFileAlreadyMissing() throws Exception {
        Path uploadsBase = tempDir.resolve("uploads");
        Path receiveDir = uploadsBase.resolve("tablet").resolve("procedures").resolve("u-part").resolve("videos");
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("video.mp4"), "12345");
        FileUploadPurgeRunIssues issues = new FileUploadPurgeRunIssues();

        FileUploadStorageSupport.purgeReceiveDirectoryArtifacts(
                "u-part", uploadsBase, receiveDir, false, issues);

        assertThat(Files.exists(receiveDir.resolve("video.mp4"))).isFalse();
        assertThat(issues.filesAlreadyMissing()).isEmpty();
    }

    @Test
    void purgeReceiveDirectoryArtifacts_stopsAscentAtUploadIdWhenProceduresHasSiblings() throws Exception {
        Path uploadsBase = tempDir.resolve("uploads");
        Path procedures = uploadsBase.resolve("tablet").resolve("procedures");
        Path receiveDir = procedures.resolve("u5").resolve("videos");
        Files.createDirectories(receiveDir);
        Files.createDirectories(procedures.resolve("u6").resolve("videos"));
        Files.writeString(receiveDir.resolve("video.mp4"), "1");
        FileUploadPurgeRunIssues issues = new FileUploadPurgeRunIssues();

        FileUploadStorageSupport.purgeReceiveDirectoryArtifacts(
                "u5", uploadsBase, receiveDir, false, issues);

        assertThat(Files.exists(receiveDir)).isFalse();
        assertThat(Files.exists(procedures.resolve("u5"))).isFalse();
        assertThat(Files.isDirectory(procedures)).isTrue();
        assertThat(Files.isDirectory(procedures.resolve("u6"))).isTrue();
        assertThat(issues.directoryNotEmpty()).isEmpty();
    }

    @Test
    void purgeReceiveDirectoryArtifacts_stopsAscentAtUploadIdForServiceLog() throws Exception {
        Path uploadsBase = tempDir.resolve("uploads");
        Path service = uploadsBase.resolve("tablet").resolve("logs").resolve("service");
        Path receiveDir = service.resolve("log-upload-1");
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("service.log"), "x");
        FileUploadPurgeRunIssues issues = new FileUploadPurgeRunIssues();

        FileUploadStorageSupport.purgeReceiveDirectoryArtifacts(
                "log-upload-1",
                uploadsBase,
                receiveDir,
                false,
                issues);

        assertThat(Files.exists(receiveDir)).isFalse();
        assertThat(Files.isDirectory(service)).isTrue();
        assertThat(Files.isDirectory(uploadsBase.resolve("tablet").resolve("logs"))).isTrue();
        assertThat(issues.directoryNotEmpty()).isEmpty();
    }
}
