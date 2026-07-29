package com.snnsportmed.edgeapp.upload;

import com.snnsportmed.edgeapp.service.impl.FileUploadReceiveFailurePersistence;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listens for receive failure events after the main receive transaction rolls back.
 * <p>
 * Audit only — does not change row status. Terminal business failures ({@code failed} status) use
 * {@link FileUploadTerminalBusinessFailureListener}.
 */
@Component
@RequiredArgsConstructor
public class FileUploadReceiveFailureListener {

    private final FileUploadReceiveFailurePersistence fileUploadReceiveFailurePersistence;

    /**
     * Writes {@code FILE_UPLOAD_FAILED} audit once the receive transaction has rolled back.
     *
     * <p>1. Fires on {@code AFTER_ROLLBACK} so the main transaction's changes are undone first.
     * <p>2. Delegates to {@link FileUploadReceiveFailurePersistence} in a separate transaction.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_ROLLBACK)
    public void onReceiveFailed(FileUploadReceiveFailedEvent event) {
        fileUploadReceiveFailurePersistence.persist(event);
    }
}
