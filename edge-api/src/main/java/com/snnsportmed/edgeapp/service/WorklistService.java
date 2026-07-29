package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.request.ReconWorklistRequest;
import com.snnsportmed.edgeapp.dto.response.ReconWorklistResponse;

public interface WorklistService {

    ReconWorklistResponse submitRecon(ReconWorklistRequest request);
}
