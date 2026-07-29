package com.snnsportmed.edgeapp.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class FileUploadCloudS3KeyBuilderTest {

    @Test
    void buildFileKey_stripsUploadIdNoFacilityPrefixForMedia() {
        String key =
                FileUploadCloudS3KeyBuilder.buildFileKey(
                        "FAC-TEST",
                        "upload-123",
                        "/procedures/upload-123/public/23432/my-key/videos/original/",
                        "clip.mp4",
                        "tablet");

        assertThat(key).isEqualTo("public/23432/my-key/videos/original/clip.mp4");
    }

    @Test
    void buildFileKey_auditLogFromTablet_includesFacilityAndDevice() {
        String key =
                FileUploadCloudS3KeyBuilder.buildFileKey(
                        "FAC-TEST",
                        "u-1",
                        "/logs/audit/u-1/",
                        "audit.log",
                        "tablet");

        assertThat(key).isEqualTo("FAC-TEST/logs/tablet/audit.log");
    }

    @Test
    void buildFileKey_auditLogFromCcu_includesFacilityAndDevice() {
        String key =
                FileUploadCloudS3KeyBuilder.buildFileKey(
                        "FAC-TEST",
                        "u-2",
                        "/logs/audit/u-2/custom/subfolder/",
                        "audit.log",
                        "ccu");

        assertThat(key).isEqualTo("FAC-TEST/logs/ccu/audit.log");
    }

    @Test
    void buildFileKey_serviceLogFromTablet_usesUploadedByDevice() {
        String key =
                FileUploadCloudS3KeyBuilder.buildFileKey(
                        "FAC-TEST",
                        "u-1",
                        "/logs/service/u-1/",
                        "service.log",
                        "tablet");

        assertThat(key).isEqualTo("FAC-TEST/logs/tablet/service.log");
    }

    @Test
    void buildFileKey_serviceLogFromCcu_usesUploadedByDevice() {
        String key =
                FileUploadCloudS3KeyBuilder.buildFileKey(
                        "FAC-TEST",
                        "u-1",
                        "/logs/service/u-1/",
                        "service.log",
                        "ccu");

        assertThat(key).isEqualTo("FAC-TEST/logs/ccu/service.log");
    }

    @Test
    void buildFileKey_logRequiresFacilityId() {
        assertThatThrownBy(
                        () ->
                                FileUploadCloudS3KeyBuilder.buildFileKey(
                                        "", "u-1", "/logs/service/u-1/", "service.log", "tablet"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("facilityId");
    }

    @Test
    void isLogLocalPath_matchesDbLocalPathAfterLeadingSlashStrip() {
        assertThat(FileUploadCloudS3KeyBuilder.isLogLocalPath("/logs/audit/u-1/")).isTrue();
        assertThat(FileUploadCloudS3KeyBuilder.isLogLocalPath("/logs/service/u-1/")).isTrue();
        assertThat(FileUploadCloudS3KeyBuilder.isLogLocalPath("/procedures/u-1/public/1/key/images/original/"))
                .isFalse();
    }

    @Test
    void buildFileKey_bulkAuditJson_notFilenameOnly() {
        String key =
                FileUploadCloudS3KeyBuilder.buildFileKey(
                        "FAC-TEST",
                        "abc-upload",
                        "/logs/audit/abc-upload/",
                        "bulk-audit-003.json",
                        "tablet");

        assertThat(key).isEqualTo("FAC-TEST/logs/tablet/bulk-audit-003.json");
    }
}
