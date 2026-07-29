package com.snnsportmed.edgeapp.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconWorklistResponse {

    private String reconId;
    private String status;
    private int matchedCount;
    private int unmatchedCount;
    private Instant timestamp;
}
