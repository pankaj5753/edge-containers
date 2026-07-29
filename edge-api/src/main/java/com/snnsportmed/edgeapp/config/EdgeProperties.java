package com.snnsportmed.edgeapp.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

@Data
@Validated
@ConfigurationProperties(prefix = "edge")
public class EdgeProperties {

    private Session session = new Session();

    @Valid
    private EventTypeCache eventTypeCache = new EventTypeCache();

    /** Binds {@code edge.app.*} (install root and upload directory). */
    @Valid
    private App app = new App();

    @Valid
    private Clp clp = new Clp();

    /** Binds {@code edge.cloud.*} (S+N Cloud API Gateway base URL). */
    @Valid
    private Cloud cloud = new Cloud();

    /** Facility identifier for this edge deployment ({@code EDGE_FACILITY_ID}). */
    private String facilityId;

    /** Binds {@code edge.fileuploadproperties.*} from yml configuration. */
    @Valid
    private FileUploadProperties fileUploadProperties = new FileUploadProperties();

    @Valid
    private Health health = new Health();

    @Valid
    private HttpClient httpClient = new HttpClient();

    @Data
    public static class App {

        /** Host root for the edge deployment (e.g. {@code C:/edge-api} or {@code /opt/edge-app}). */
        @NotNull
        private String basePath;

        /** Directory where upload bytes are stored (absolute or normalized path). */
        @NotNull
        private String uploadsPath;
    }

    @Data
    public static class EventTypeCache {

        @Min(1)
        private int ttlMinutes;
    }

    @Data
    public static class Session {

        @Min(1)
        private int ttlMinutes;

        private long maxEntries;

        private Duration ttl;

        @Min(1)
        @Max(99)
        private int mfaMaxAttempts;
    }

    @Data
    public static class Clp {

        private String authExchangeBaseUrl;

        @DecimalMin(value = "0.001", inclusive = true)
        @DecimalMax(value = "600", inclusive = true)
        private double authExchangeTimeoutSeconds;

        private String clientIdentifier;
    }

    @Data
    public static class Cloud {

        /** API Gateway stage base URL ({@code EDGE_CLOUD_BASE_URL}). */
        private String baseUrl;

        /** AWS region for S3 presigned URL requests ({@code EDGE_CLOUD_S3_REGION}). */
        private String s3Region;
    }

    @Data
    public static class HttpClient {

        /** Outbound {@link java.net.http.HttpClient} connect timeout. Default in application.yml. */
        @Positive
        private int connectTimeoutSeconds;
    }

    @Data
    public static class Health {

        @Min(1)
        private int connectionValidationTimeoutSeconds;
    }

    @Data
    public static class FileUploadProperties {

        @Positive
        private long singleThresholdBytes;

        @Positive
        private long defaultChunkSizeBytes;

        @Positive
        private long diskSafetyBufferBytes;

        /** Bound from {@code FILE_UPLOAD_IMAGE_EXTENSIONS} (comma-separated). */
        @NotEmpty
        private List<String> imageExtensions;

        /** Bound from {@code FILE_UPLOAD_VIDEO_EXTENSIONS} (comma-separated). */
        @NotEmpty
        private List<String> videoExtensions;

        /** Bound from {@code FILE_UPLOAD_LOG_EXTENSIONS} (comma-separated). */
        @NotEmpty
        private List<String> logExtensions;

        /** Bound from {@code FILE_UPLOAD_DICOM_EXTENSIONS} (comma-separated). */
        @NotEmpty
        private List<String> dicomExtensions;

        /** Bound from {@code FILE_UPLOAD_AUDIO_EXTENSIONS} (comma-separated). */
        @NotEmpty
        private List<String> audioExtensions;

        /** Bound from {@code FILE_UPLOAD_DOCUMENT_EXTENSIONS} (comma-separated). */
        @NotEmpty
        private List<String> documentExtensions;

        /** Bound from {@code FILE_UPLOAD_OTHER_EXTENSIONS} (comma-separated). */
        @NotEmpty
        private List<String> otherExtensions;

        @NotNull
        private String pathImages;

        @NotNull
        private String pathVideos;

        @NotNull
        private String pathAudio;

        @NotNull
        private String pathPdfs;

        @NotNull
        private String pathTextAnnotations;

        @NotNull
        private String pathDocuments;

        @NotNull
        private String pathDicom;

        @NotNull
        private String pathServiceLog;

        @NotNull
        private String pathAuditLog;

        @NotEmpty
        private List<String> allPaths;

        /** Comma-separated allowed {@code file_type} values (e.g. image, video, log). */
        @NotEmpty
        private List<String> allowedFileTypes;

        @NotNull
        private String fileTypeImage;

        @NotNull
        private String fileTypeVideo;

        @NotNull
        private String fileTypeLog;

        @NotNull
        private String fileTypeDicom;

        @NotNull
        private String fileTypeAudio;

        @NotNull
        private String fileTypeDocument;

        @NotNull
        private String fileTypeOther;

        /** Document extensions routed to {@link #pathPdfs}. */
        @NotEmpty
        private List<String> documentPathPdfsExtensions;

        /** Document extensions routed to {@link #pathTextAnnotations}. */
        @NotEmpty
        private List<String> documentPathHtmlExtensions;

        /** Document extensions routed to {@link #pathDocuments}. */
        @NotEmpty
        private List<String> documentPathDocumentsExtensions;

        /** Comma-separated allowed {@code initiated_by} values (e.g. tablet, ccu). */
        @NotEmpty
        private List<String> allowedInitiatedBy;

        @NotNull
        private String initiatedByTablet;

        @NotNull
        private String initiatedByCcu;

        /** Tablet/CCU routing base path: {@code /procedures/{uploadid}/}. */
        @NotNull
        private String basePathProcedures;

        @NotNull
        private String basePathLogsService;

        @NotNull
        private String basePathLogsAudit;

        private String s3BucketCloudMedia;

        private String s3BucketCloudLogs;

        @Valid
        private FileUploadPurgeProperties purge = new FileUploadPurgeProperties();

        @Valid
        private FileUploadTransferProperties transfer = new FileUploadTransferProperties();
    }

    @Data
    public static class FileUploadTransferProperties {

        /** When false, the scheduled cloud transfer worker does not run. Default in application.yml. */
        private boolean enabled;

        /** Delay between scheduler runs ({@code FILE_UPLOAD_SINGLE_CLOUD_TRANSFER_INTERVAL_SECONDS}). Default in application.yml. */
        @Positive
        private int intervalSeconds;

        /** Delay between multipart scheduler runs ({@code FILE_UPLOAD_MULTIPART_CLOUD_TRANSFER_INTERVAL_SECONDS}). Default in application.yml. */
        @Positive
        private int multipartIntervalSeconds;

        /** Max parallel single-PUT transfers per scheduler tick. Default in application.yml. */
        @Positive
        private int maxConcurrent;

        /** Fast-phase failures before deferred retry scheduling begins. Default in application.yml. */
        @Positive
        private int maxRetries;

        /** Deferred transfer attempts after fast retries are exhausted (one try per interval). Default in application.yml. */
        @Positive
        private int deferredRetryAttempts;

        /** Hours between deferred retry attempts ({@code T+12h}, {@code T+24h}, … from first deferred entry). Default in application.yml. */
        @Positive
        private int deferredRetryIntervalHours;

        /** Facility M2M bearer token for the presigned URL API ({@code FACILITY_M2M_TOKEN}). */
        private String facilityM2mToken;

        /** Outbound HTTP timeout for presign and S3 PUT. Default in application.yml. */
        @Positive
        private int timeoutSeconds;

        /**
         * Reclaim rows stuck in {@code transfer_inprogress} longer than this ({@code
         * FILE_UPLOAD_CLOUD_TRANSFER_STALE_CLAIM_MINUTES}); must be at least twice {@link #timeoutSeconds}. Default in application.yml.
         */
        @Positive
        private int staleClaimMinutes;
    }

    @Data
    public static class FileUploadPurgeProperties {

        /** When false, the scheduled purge job does not run. Default in application.yml. */
        private boolean enabled;

        /** Spring 6-field cron in {@link #cronZone}. Default in application.yml. */
        @NotNull
        private String cron;

        /** IANA zone for {@link #cron} (e.g. {@code UTC}, {@code America/New_York}). Default in application.yml. */
        @NotNull
        private String cronZone;

        @Min(0)
        private int retentionDays;

        @Positive
        private int batchSize;

        /** When true, log what would be deleted without removing files. Default in application.yml. */
        private boolean dryRun;
    }
}
