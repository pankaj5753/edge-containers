package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class FileUploadCloudTransferSupportTest {

    @Test
    void minimumStaleClaimMinutes_isTwiceTimeoutRoundedUp() {
        assertThat(FileUploadCloudTransferSupport.minimumStaleClaimMinutes(120)).isEqualTo(4);
        assertThat(FileUploadCloudTransferSupport.minimumStaleClaimMinutes(90)).isEqualTo(3);
        assertThat(FileUploadCloudTransferSupport.minimumStaleClaimMinutes(61)).isEqualTo(3);
    }

    @Test
    void validateTransferProperties_acceptsDefaultStaleClaimWithDefaultTimeout() {
        EdgeProperties.FileUploadTransferProperties transfer = new EdgeProperties.FileUploadTransferProperties();
        transfer.setTimeoutSeconds(120);
        transfer.setStaleClaimMinutes(15);

        assertThatCode(() -> FileUploadCloudTransferSupport.validateTransferProperties(transfer))
                .doesNotThrowAnyException();
    }

    @Test
    void validateTransferProperties_rejectsStaleClaimBelowTwiceTimeout() {
        EdgeProperties.FileUploadTransferProperties transfer = new EdgeProperties.FileUploadTransferProperties();
        transfer.setTimeoutSeconds(120);
        transfer.setStaleClaimMinutes(3);

        assertThatThrownBy(() -> FileUploadCloudTransferSupport.validateTransferProperties(transfer))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FILE_UPLOAD_CLOUD_TRANSFER_STALE_CLAIM_MINUTES");
    }

    @Test
    void retryPolicy_terminalAfterSevenFailuresWithDefaultBudget() {
        assertThat(FileUploadCloudTransferSupport.isFastPhaseRetry(1, 3)).isTrue();
        assertThat(FileUploadCloudTransferSupport.isFastPhaseRetry(2, 3)).isTrue();
        assertThat(FileUploadCloudTransferSupport.isDeferredPhaseRetry(3, 3, 4)).isTrue();
        assertThat(FileUploadCloudTransferSupport.isDeferredPhaseRetry(6, 3, 4)).isTrue();
        assertThat(FileUploadCloudTransferSupport.isTerminalFailure(7, 3, 4)).isTrue();
        assertThat(FileUploadCloudTransferSupport.isTerminalFailure(6, 3, 4)).isFalse();
    }

    @Test
    void computeDeferredNextRunTime_chainsFromExistingSchedule() {
        Instant now = Instant.parse("2026-06-30T10:00:00Z");
        Instant existing = Instant.parse("2026-06-30T22:00:00Z");

        assertThat(
                        FileUploadCloudTransferSupport.computeDeferredNextRunTime(
                                now, null, 3, 3, 12))
                .isEqualTo(Instant.parse("2026-06-30T22:00:00Z"));
        assertThat(
                        FileUploadCloudTransferSupport.computeDeferredNextRunTime(
                                now, existing, 4, 3, 12))
                .isEqualTo(Instant.parse("2026-07-01T10:00:00Z"));
    }
}
