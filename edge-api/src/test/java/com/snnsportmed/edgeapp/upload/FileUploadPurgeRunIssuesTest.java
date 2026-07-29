package com.snnsportmed.edgeapp.upload;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.FileSystemException;
import org.junit.jupiter.api.Test;

class FileUploadPurgeRunIssuesTest {

    @Test
    void formatIoFailureReason_fileSystemException_usesReasonNotLongPath() {
        String longPath =
                "/opt/edge-app/uploads/tablet/procedures/2329a438-cf3f-430a-8a53-c6dc1d5d8a43/public/23432/bulk-upload-test/images/original/bulk-test-491.jpg";
        IOException ex = new FileSystemException(longPath, null, "Operation not permitted");

        assertThat(FileUploadPurgeRunIssues.formatIoFailureReason(ex))
                .isEqualTo("FileSystemException: Operation not permitted");
    }

    @Test
    void formatIoFailureReason_messageWithPathAndReason_extractsTail() {
        IOException ex =
                new IOException(
                        "/opt/edge-app/uploads/tablet/procedures/u1/public/file.jpg: Permission denied");

        assertThat(FileUploadPurgeRunIssues.formatIoFailureReason(ex))
                .isEqualTo("IOException: Permission denied");
    }

    @Test
    void recordDeleteFailed_storesFormattedReason() {
        FileUploadPurgeRunIssues issues = new FileUploadPurgeRunIssues();
        IOException ex = new FileSystemException("/very/long/path/file.jpg", null, "Operation not permitted");

        issues.recordDeleteFailed("upload-1", ex);

        assertThat(issues.deleteFailed()).containsEntry("upload-1", "FileSystemException: Operation not permitted");
        assertThat(FileUploadPurgeRunIssues.formatUploadIdsWithReasons(issues.deleteFailed()))
                .isEqualTo("[upload-1(FileSystemException: Operation not permitted)]");
    }
}
