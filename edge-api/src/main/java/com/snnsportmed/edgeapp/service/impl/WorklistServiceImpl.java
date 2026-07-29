package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.dto.request.ReconEntryRequest;
import com.snnsportmed.edgeapp.dto.request.ReconWorklistRequest;
import com.snnsportmed.edgeapp.dto.response.ReconWorklistResponse;
import com.snnsportmed.edgeapp.service.WorklistService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Service
public class WorklistServiceImpl implements WorklistService {

    private static final String STATUS_MATCHED = "MATCHED";
    private static final String STATUS_UNMATCHED = "UNMATCHED";

    private static final DateTimeFormatter RECON_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final AtomicInteger reconSequence = new AtomicInteger(1);

    @Override
    public ReconWorklistResponse submitRecon(ReconWorklistRequest request) {
        int matched = 0;
        int unmatched = 0;
        for (ReconEntryRequest entry : request.getReconEntries()) {
            if (STATUS_MATCHED.equals(entry.getReconStatus())) {
                matched++;
            } else if (STATUS_UNMATCHED.equals(entry.getReconStatus())) {
                unmatched++;
            }
        }

        Instant timestamp = Instant.now();
        String datePart = LocalDate.ofInstant(timestamp, ZoneOffset.UTC).format(RECON_DATE);
        String reconId = String.format("RECON-%s-%03d", datePart, reconSequence.getAndIncrement());

        log.debug("Recon worklist persisted stub: reconId={}, matched={}, unmatched={}",
                reconId, matched, unmatched);

        return ReconWorklistResponse.builder()
                .reconId(reconId)
                .status("PERSISTED")
                .matchedCount(matched)
                .unmatchedCount(unmatched)
                .timestamp(timestamp)
                .build();
    }
}
