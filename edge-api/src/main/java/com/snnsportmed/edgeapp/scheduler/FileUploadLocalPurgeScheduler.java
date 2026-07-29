package com.snnsportmed.edgeapp.scheduler;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadPurgeConstants;
import com.snnsportmed.edgeapp.service.FileUploadLocalPurgeService;
import jakarta.annotation.PostConstruct;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Scheduled trigger for local upload disk purge. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "edge.fileuploadproperties.purge",
        name = "enabled",
        havingValue = "true")
public class FileUploadLocalPurgeScheduler {

    private static final Logger log = LoggerFactory.getLogger(FileUploadLocalPurgeScheduler.class);

    private final FileUploadLocalPurgeService fileUploadLocalPurgeService;
    private final EdgeProperties edgeProperties;

    @PostConstruct
    void logPurgeSchedule() {
        EdgeProperties.FileUploadPurgeProperties purge =
                edgeProperties.getFileUploadProperties().getPurge();
        ZoneId effectiveZone = resolveCronZone(purge.getCronZone());
        String configuredZone = purge.getCronZone();
        log.info(
                "{} schedule cron={} zone={} configured_zone={}",
                FileUploadPurgeConstants.LOG_UPLOAD_PURGE,
                purge.getCron(),
                effectiveZone,
                configuredZone);
    }

    static ZoneId resolveCronZone(String configuredZone) {
        if (!StringUtils.hasText(configuredZone)) {
            throw new IllegalStateException(
                    "FILE_UPLOAD_PURGE_CRON_ZONE must be configured via application.yml");
        }
        return ZoneId.of(configuredZone.trim());
    }

    @Scheduled(
            cron = "${edge.fileuploadproperties.purge.cron}",
            zone = "${edge.fileuploadproperties.purge.cron-zone}")
    public void purgeAgedLocalUploadFiles() {
        try {
            fileUploadLocalPurgeService.runPurge();
        } catch (Exception e) {
            fileUploadLocalPurgeService.recordPurgeRunFailed(e.getMessage());
            log.error("{} scheduled_run_failed detail={}", FileUploadPurgeConstants.LOG_UPLOAD_PURGE, e.getMessage(), e);
        }
    }
}
