package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.dto.request.DicomStoreStatusRequest;
import com.snnsportmed.edgeapp.dto.response.DicomStoreStatusResponse;
import com.snnsportmed.edgeapp.service.DicomStoreStatusService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class DicomStoreStatusServiceImpl implements DicomStoreStatusService {

    @Override
    public DicomStoreStatusResponse receiveStoreStatus(DicomStoreStatusRequest request) {
        log.info(
                "DICOM store status callback: procedureId={}, studyInstanceUid={}, pacsStoreStatus={}, "
                        + "emrLinkStatus={}, emrDocumentReferenceId={}, timestamp={}",
                request.getProcedureId(),
                request.getStudyInstanceUid(),
                request.getPacsStoreStatus(),
                request.getEmrLinkStatus(),
                request.getEmrDocumentReferenceId(),
                request.getTimestamp());

        return DicomStoreStatusResponse.builder()
                .acknowledged(true)
                .emrViewerUrl(request.getEmrViewerUrl())
                .build();
    }
}
