package com.snnsportmed.edgeapp.upload;

import com.snnsportmed.edgeapp.service.impl.FileUploadReceiveFailurePersistence;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Persists {@code status = failed} and {@code FILE_UPLOAD_FAILED} audit after terminal business rollback.
 *
 * <p>Sync {@code AFTER_ROLLBACK} only — not {@code @Async} — mirrors {@link FileUploadReceiveFailureListener}.
 */
@Component
@RequiredArgsConstructor
public class FileUploadTerminalBusinessFailureListener {

    private final FileUploadReceiveFailurePersistence fileUploadReceiveFailurePersistence;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_ROLLBACK)
    public void onTerminalBusinessFailed(FileUploadTerminalBusinessFailedEvent event) {
        fileUploadReceiveFailurePersistence.persistTerminalBusinessFailure(event);
    }
}
