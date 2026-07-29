package com.snnsportmed.edgeapp.enums;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class FileUploadStatusTest {

    @Test
    void asDb_transferInProgress_returnsWireValue() {
        assertThat(FileUploadStatus.TRANSFER_INPROGRESS.asDb()).isEqualTo("transfer_inprogress");
    }

    @ParameterizedTest
    @MethodSource("notEligibleStatuses")
    void isFileStatusNotEligibleToProcess_blocksTerminalStatuses(String status) {
        assertThat(FileUploadStatus.isFileStatusNotEligibleToProcess(status)).isTrue();
    }

    @ParameterizedTest
    @MethodSource("eligibleReceiveStatuses")
    void isFileStatusNotEligibleToProcess_allowsActiveReceiveStatuses(String status) {
        assertThat(FileUploadStatus.isFileStatusNotEligibleToProcess(status)).isFalse();
    }

    @Test
    void isSinglePutReceiveEligible_onlyInitiated() {
        assertThat(FileUploadStatus.isSinglePutReceiveEligible(FileUploadStatus.INITIATED.asDb())).isTrue();
        assertThat(FileUploadStatus.isSinglePutReceiveEligible(FileUploadStatus.RECEIVING.asDb())).isFalse();
        assertThat(FileUploadStatus.isSinglePutReceiveEligible(FileUploadStatus.TRANSFER_PENDING.asDb())).isFalse();
        assertThat(FileUploadStatus.isSinglePutReceiveEligible(FileUploadStatus.FAILED.asDb())).isFalse();
    }

    @ParameterizedTest
    @MethodSource("chunkReceiveEligibleStatuses")
    void isChunkReceiveEligible_allowsInitiatedReceivingAndReceived(String status) {
        assertThat(FileUploadStatus.isChunkReceiveEligible(status)).isTrue();
    }

    @ParameterizedTest
    @MethodSource("notEligibleStatuses")
    void isChunkReceiveEligible_blocksTerminalStatuses(String status) {
        assertThat(FileUploadStatus.isChunkReceiveEligible(status)).isFalse();
    }

    @Test
    void isChunkFullRedoStatus_onlyReceived() {
        assertThat(FileUploadStatus.isChunkFullRedoStatus(FileUploadStatus.RECEIVED.asDb())).isTrue();
        assertThat(FileUploadStatus.isChunkFullRedoStatus(FileUploadStatus.TRANSFER_PENDING.asDb())).isFalse();
        assertThat(FileUploadStatus.isChunkFullRedoStatus(FileUploadStatus.RECEIVING.asDb())).isFalse();
    }

    private static Stream<String> notEligibleStatuses() {
        return Stream.of(
                FileUploadStatus.COMPLETED.asDb(),
                FileUploadStatus.TRANSFER_INPROGRESS.asDb(),
                FileUploadStatus.TRANSFER_PENDING.asDb(),
                FileUploadStatus.FAILED.asDb(),
                FileUploadStatus.LOCAL_ONLY.asDb());
    }

    private static Stream<String> eligibleReceiveStatuses() {
        return Stream.of(
                FileUploadStatus.INITIATED.asDb(),
                FileUploadStatus.RECEIVING.asDb(),
                FileUploadStatus.RECEIVED.asDb());
    }

    private static Stream<String> chunkReceiveEligibleStatuses() {
        return Stream.of(
                FileUploadStatus.INITIATED.asDb(),
                FileUploadStatus.RECEIVING.asDb(),
                FileUploadStatus.RECEIVED.asDb());
    }
}
