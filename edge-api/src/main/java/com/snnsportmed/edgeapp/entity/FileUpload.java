package com.snnsportmed.edgeapp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "file_uploads")
@EqualsAndHashCode(callSuper = false)
public class FileUpload extends BaseEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = -1823482587199091399L;

    @Column(name = "upload_id", unique = true, nullable = false)
    private String uploadid;

    @Column(name = "procedure_id")
    private String procedureid;

    @Column(name = "file_name",  nullable = false)
    private String filename;

    @Column(name = "file_type",  nullable = false)
    private String filetype;

    @Column(name = "file_size_bytes",  nullable = false)
    private Long filesizebytes;

    @Column(name = "checksum_sha256",  nullable = false)
    private String contentHash;

    @Column(name = "upload_strategy",  nullable = false)
    private String uploadstrategy;

    @Column(name = "total_chunks")
    private Integer totalchunks;

    @Column(name = "received_chunks")
    private Integer receivedchunks;

    @Column(name = "local_path")
    private String localpath;

    @Column(name = "s3_bucket")
    private String s3bucket;

    @Column(name = "s3_key")
    private String s3key;

    /**
     * Destination: {@code 0}=LOCAL, {@code 1}=CLOUD, {@code 2}=PACS ({@link
     * com.snnsportmed.edgeapp.enums.TargetServiceType#getCode()}).
     */
    @Column(name = "external_upload_required", nullable = false, columnDefinition = "TINYINT NOT NULL DEFAULT 0")
    private Integer externaluploadrequired;

    @Column(name = "status",  nullable = false)
    private String status;

    @Column(name = "retry_count",  nullable = false)
    private Integer retrycount;

    @Column(name = "uploaded_by")
    private String uploadedby;

    @Column(name = "uploaded_by_device",  nullable = false)
    private String uploadedbydevice;

    @Column(name = "received_at")
    private Instant receivedat;

    @Column(name = "completed_at")
    private Instant completedat;

    /** Set when local disk purge finished successfully for this row (deleted or already missing on disk). */
    @Column(name = "local_disk_purged_at")
    private Instant localdiskpurgedat;

    /** Earliest time the cloud transfer worker may pick this row again (deferred retry phase). */
    @Column(name = "next_run_time")
    private Instant nextruntime;

}
