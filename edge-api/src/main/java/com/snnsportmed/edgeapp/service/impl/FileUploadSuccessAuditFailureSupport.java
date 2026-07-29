package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** Best-effort compensating audit when upload work succeeded but the success audit row failed. */
@Service
@RequiredArgsConstructor
public class FileUploadSuccessAuditFailureSupport {

    private final FileUploadReceiveFailurePersistence fileUploadReceiveFailurePersistence;

    /**
     * Chunk receive: log server error and persist {@code FILE_UPLOAD_CHUNK_AUDIT_FAILED}. Never throws.
     */
    void handleChunkSuccessAuditFailure(
            Logger log,
            String uploadId,
            int chunkNumber,
            FileUpload row,
            HttpServletRequest request,
            Exception cause) {
        String detail = cause.getMessage() == null ? "" : cause.getMessage();
        log.error(
                "{} audit_persist_failed upload_id={} chunk_number={} jwt_username={} detail={}",
                FileUploadConstants.LOG_RECEIVE_CHUNK,
                uploadId,
                chunkNumber,
                FileUploadConstants.jwtUsernameForLog(
                        JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null)),
                detail,
                cause);
        fileUploadReceiveFailurePersistence.persistChunkSuccessAuditFailure(
                uploadId,
                chunkNumber,
                row.getFilename(),
                resolveAuditActorFromJwt(),
                resolveClientIp(request));
    }

    /**
     * /complete or single PUT: log server error and persist {@code FILE_UPLOAD_COMPLETE_AUDIT_FAILED}. Never throws.
     */
    void handleStoredSuccessAuditFailure(
            String logPrefix,
            Logger log,
            String uploadId,
            FileUpload row,
            HttpServletRequest request,
            Exception cause) {
        String detail = cause.getMessage() == null ? "" : cause.getMessage();
        log.error(
                "{} audit_persist_failed upload_id={} jwt_username={} detail={}",
                logPrefix,
                uploadId,
                FileUploadConstants.jwtUsernameForLog(
                        JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null)),
                detail,
                cause);
        fileUploadReceiveFailurePersistence.persistStoredSuccessAuditFailure(
                uploadId,
                row.getFilename(),
                row.getFilesizebytes(),
                resolveAuditActorFromJwt(),
                resolveClientIp(request));
    }

    private static String resolveAuditActorFromJwt() {
        Optional<String> jwtUsername = JwtUsernameExtractor.resolveUsernameFromSecurityContext();
        String uploadedBy = jwtUsername.orElse(null);
        return StringUtils.hasText(uploadedBy) ? uploadedBy : null;
    }

    private static String resolveClientIp(HttpServletRequest request) {
        String ip = ClientIpResolver.resolve(request);
        return StringUtils.hasText(ip) ? ip : null;
    }
}
