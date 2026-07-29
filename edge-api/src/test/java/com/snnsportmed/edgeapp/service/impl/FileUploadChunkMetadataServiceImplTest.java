package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FileUploadChunkMetadataServiceImplTest {

    @Mock
    private FileUploadRepository fileUploadRepository;

    @InjectMocks
    private FileUploadChunkMetadataServiceImpl service;

    @TempDir
    Path receiveDir;

    @Test
    void afterChunkStored_dbCountAtTotal_withoutDiskChunks_staysReceivingAndZeroDiskCount() {
        String uploadId = "upl-test-1";
        FileUpload row = row(uploadId, 3, 3, FileUploadStatus.RECEIVING.asDb());

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));

        FileUpload updated = service.afterChunkStored(uploadId, receiveDir, true);

        assertThat(updated.getStatus()).isEqualTo(FileUploadStatus.RECEIVING.asDb());
        assertThat(updated.getReceivedchunks()).isZero();
        verify(fileUploadRepository).save(row);
    }

    @Test
    void afterChunkStored_allChunksOnDisk_setsReceived() {
        String uploadId = "upl-all-on-disk";
        writeChunks(1, 2, 3);

        FileUpload locked = row(uploadId, 3, 2, FileUploadStatus.RECEIVING.asDb());
        FileUpload afterIncrement = row(uploadId, 3, 3, FileUploadStatus.RECEIVING.asDb());

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(locked));
        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(afterIncrement));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));

        FileUpload updated = service.afterChunkStored(uploadId, receiveDir, false);

        verify(fileUploadRepository)
                .incrementReceivedChunksIfBelowTotal(
                        eq(uploadId), eq(FileUploadStatus.RECEIVING.asDb()), any(Instant.class));
        assertThat(updated.getStatus()).isEqualTo(FileUploadStatus.RECEIVED.asDb());
        assertThat(updated.getReceivedchunks()).isEqualTo(3);
    }

    @Test
    void afterChunkStored_incrementAheadOfDisk_reconcilesDownToReceiving() {
        String uploadId = "upl-reconcile-down";
        writeChunks(1, 2, 3, 5, 6, 7, 8, 9, 10);

        FileUpload locked = row(uploadId, 10, 9, FileUploadStatus.RECEIVING.asDb());
        FileUpload afterIncrement = row(uploadId, 10, 10, FileUploadStatus.RECEIVING.asDb());

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(locked));
        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(afterIncrement));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));

        FileUpload updated = service.afterChunkStored(uploadId, receiveDir, false);

        assertThat(updated.getStatus()).isEqualTo(FileUploadStatus.RECEIVING.asDb());
        assertThat(updated.getReceivedchunks()).isEqualTo(9);
    }

    @Test
    void afterChunkStored_newChunk_callsIncrementWithUtcInstant() {
        String uploadId = "upl-test-new-chunk";
        writeChunks(1);

        FileUpload locked = row(uploadId, 3, 0, FileUploadStatus.INITIATED.asDb());
        FileUpload afterIncrement = row(uploadId, 3, 1, FileUploadStatus.RECEIVING.asDb());

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(locked));
        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(afterIncrement));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));

        service.afterChunkStored(uploadId, receiveDir, false);

        verify(fileUploadRepository)
                .incrementReceivedChunksIfBelowTotal(
                        eq(uploadId), eq(FileUploadStatus.RECEIVING.asDb()), any(Instant.class));
    }

    private FileUpload row(String uploadId, int totalChunks, int receivedChunks, String status) {
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setTotalchunks(totalChunks);
        row.setReceivedchunks(receivedChunks);
        row.setStatus(status);
        return row;
    }

    private void writeChunks(int... numbers) {
        for (int n : numbers) {
            try {
                Files.writeString(receiveDir.resolve("chunk_" + n), "x");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
