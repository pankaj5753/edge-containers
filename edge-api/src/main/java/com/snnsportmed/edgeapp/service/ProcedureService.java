package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.response.ProcedureDetailResponse;
import com.snnsportmed.edgeapp.dto.response.ProceduresListResponse;

public interface ProcedureService {

    ProceduresListResponse listProcedures(String status);

    ProcedureDetailResponse getProcedure(String procedureId);
}
