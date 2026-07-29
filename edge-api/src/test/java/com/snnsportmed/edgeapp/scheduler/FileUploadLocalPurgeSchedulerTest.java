package com.snnsportmed.edgeapp.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class FileUploadLocalPurgeSchedulerTest {

    @Test
    void resolveCronZone_requiresConfiguredZone() {
        assertThatThrownBy(() -> FileUploadLocalPurgeScheduler.resolveCronZone(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FILE_UPLOAD_PURGE_CRON_ZONE");
        assertThatThrownBy(() -> FileUploadLocalPurgeScheduler.resolveCronZone(""))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> FileUploadLocalPurgeScheduler.resolveCronZone("   "))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void resolveCronZone_usesConfiguredZoneWhenSet() {
        assertThat(FileUploadLocalPurgeScheduler.resolveCronZone("America/New_York"))
                .isEqualTo(ZoneId.of("America/New_York"));
    }
}
