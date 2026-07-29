package com.snnsportmed.edgeapp.repository;

import com.snnsportmed.edgeapp.entity.FileUpload;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface FileUploadRepository extends JpaRepository<FileUpload, Long> {

    Optional<FileUpload> findByUploadid(String uploadid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from FileUpload f where f.uploadid = :uploadid")
    Optional<FileUpload> findByUploadidForUpdate(@Param("uploadid") String uploadid);

    /**
     * Atomically bumps {@code received_chunks} when still below {@code total_chunks}.
     * {@code updatedAt} is a UTC instant supplied by the application (not MySQL {@code CURRENT_TIMESTAMP}).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @SuppressWarnings("SqlNoDataSourceInspection")
    @Query(
            value =
                    "UPDATE file_uploads "
                            + "SET received_chunks = received_chunks + 1, "
                            + "status = :receivingStatus, "
                            + "updated_at = :updatedAt "
                            + "WHERE upload_id = :uploadId "
                            + "AND received_chunks < total_chunks",
            nativeQuery = true)
    void incrementReceivedChunksIfBelowTotal(
            @Param("uploadId") String uploadId,
            @Param("receivingStatus") String receivingStatus,
            @Param("updatedAt") Instant updatedAt);

    /**
     * Rows eligible for local disk purge: eligible status, older than cutoff, not yet marked purged, keyset on {@code id}.
     */
    @Query(
            "SELECT f FROM FileUpload f "
                    + "WHERE f.status IN :statuses "
                    + "AND f.createdAt < :createdAtBefore "
                    + "AND f.localdiskpurgedat IS NULL "
                    + "AND f.id > :idExclusive "
                    + "ORDER BY f.id ASC")
    List<FileUpload> findEligibleForLocalDiskPurge(
            @Param("statuses") Collection<String> statuses,
            @Param("createdAtBefore") Instant createdAtBefore,
            @Param("idExclusive") Long idExclusive,
            org.springframework.data.domain.Pageable pageable);

    /**
     * Idempotent marker after a successful purge outcome for one row (disk deleted or already missing).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @SuppressWarnings("SqlNoDataSourceInspection")
    @Query(
            value =
                    "UPDATE file_uploads "
                            + "SET local_disk_purged_at = :purgedAt, "
                            + "updated_at = CURRENT_TIMESTAMP "
                            + "WHERE id = :id "
                            + "AND local_disk_purged_at IS NULL",
            nativeQuery = true)
    int markLocalDiskPurged(@Param("id") Long id, @Param("purgedAt") Instant purgedAt);

    /**
     * FIFO batch of rows eligible for single-PUT cloud transfer.
     * Fast-phase rows ({@code next_run_time IS NULL}) are eligible immediately; deferred rows wait until
     * {@code next_run_time <= now}.
     */
    @Query(
            "SELECT f FROM FileUpload f "
                    + "WHERE f.status = :status "
                    + "AND f.externaluploadrequired = :cloudRequired "
                    + "AND f.filesizebytes <= :maxBytes "
                    + "AND (f.nextruntime IS NULL OR f.nextruntime <= :now) "
                    + "AND f.id > :idExclusive "
                    + "ORDER BY f.createdAt ASC, f.id ASC")
    List<FileUpload> findEligibleForSinglePutCloudTransfer(
            @Param("status") String status,
            @Param("cloudRequired") int cloudRequired,
            @Param("maxBytes") long maxBytes,
            @Param("now") Instant now,
            @Param("idExclusive") Long idExclusive,
            org.springframework.data.domain.Pageable pageable);

    /**
     * FIFO batch of rows eligible for multipart cloud transfer ({@code file_size_bytes > minBytes}).
     */
    @Query(
            "SELECT f FROM FileUpload f "
                    + "WHERE f.status = :status "
                    + "AND f.externaluploadrequired = :cloudRequired "
                    + "AND f.filesizebytes > :minBytes "
                    + "AND (f.nextruntime IS NULL OR f.nextruntime <= :now) "
                    + "AND f.id > :idExclusive "
                    + "ORDER BY f.createdAt ASC, f.id ASC")
    List<FileUpload> findEligibleForMultipartCloudTransfer(
            @Param("status") String status,
            @Param("cloudRequired") int cloudRequired,
            @Param("minBytes") long minBytes,
            @Param("now") Instant now,
            @Param("idExclusive") Long idExclusive,
            org.springframework.data.domain.Pageable pageable);

    /**
     * Atomically claims a row for transfer ({@code transfer_pending} → {@code transfer_inprogress}).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @SuppressWarnings("SqlNoDataSourceInspection")
    @Query(
            value =
                    "UPDATE file_uploads "
                            + "SET status = :inProgressStatus, updated_at = CURRENT_TIMESTAMP "
                            + "WHERE id = :id AND status = :pendingStatus "
                            + "AND (next_run_time IS NULL OR next_run_time <= :now)",
            nativeQuery = true)
    int claimForCloudTransfer(
            @Param("id") Long id,
            @Param("pendingStatus") String pendingStatus,
            @Param("inProgressStatus") String inProgressStatus,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @SuppressWarnings("SqlNoDataSourceInspection")
    @Query(
            value =
                    "UPDATE file_uploads "
                            + "SET status = :completedStatus, "
                            + "s3_key = :s3Key, "
                            + "completed_at = :completedAt, "
                            + "updated_at = CURRENT_TIMESTAMP "
                            + "WHERE id = :id AND status = :inProgressStatus",
            nativeQuery = true)
    int markCloudTransferCompleted(
            @Param("id") Long id,
            @Param("inProgressStatus") String inProgressStatus,
            @Param("completedStatus") String completedStatus,
            @Param("s3Key") String s3Key,
            @Param("completedAt") Instant completedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @SuppressWarnings("SqlNoDataSourceInspection")
    @Query(
            value =
                    "UPDATE file_uploads "
                            + "SET status = :pendingStatus, "
                            + "retry_count = retry_count + 1, "
                            + "next_run_time = :nextRunTime, "
                            + "updated_at = CURRENT_TIMESTAMP "
                            + "WHERE id = :id AND status = :inProgressStatus",
            nativeQuery = true)
    int revertCloudTransferForRetry(
            @Param("id") Long id,
            @Param("inProgressStatus") String inProgressStatus,
            @Param("pendingStatus") String pendingStatus,
            @Param("nextRunTime") Instant nextRunTime);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @SuppressWarnings("SqlNoDataSourceInspection")
    @Query(
            value =
                    "UPDATE file_uploads "
                            + "SET status = :failedStatus, "
                            + "retry_count = retry_count + 1, "
                            + "updated_at = CURRENT_TIMESTAMP "
                            + "WHERE id = :id AND status = :inProgressStatus",
            nativeQuery = true)
    int markCloudTransferFailed(
            @Param("id") Long id,
            @Param("inProgressStatus") String inProgressStatus,
            @Param("failedStatus") String failedStatus);

    /**
     * Reclaims rows stuck in {@code transfer_inprogress} with {@code updated_at} older than {@code staleBefore}.
     * Resets {@code retry_count} so the row gets a full retry budget on the next pass.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @SuppressWarnings("SqlNoDataSourceInspection")
    @Query(
            value =
                    "UPDATE file_uploads "
                            + "SET status = :pendingStatus, "
                            + "retry_count = 0, "
                            + "next_run_time = NULL, "
                            + "updated_at = CURRENT_TIMESTAMP "
                            + "WHERE status = :inProgressStatus "
                            + "AND updated_at < :staleBefore",
            nativeQuery = true)
    int revertStaleCloudTransferClaims(
            @Param("inProgressStatus") String inProgressStatus,
            @Param("pendingStatus") String pendingStatus,
            @Param("staleBefore") Instant staleBefore);
}
