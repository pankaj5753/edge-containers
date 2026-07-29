package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.request.DicomStoreStatusRequest;
import com.snnsportmed.edgeapp.dto.response.DicomStoreStatusResponse;

public interface DicomStoreStatusService {

    DicomStoreStatusResponse receiveStoreStatus(DicomStoreStatusRequest request);
}
