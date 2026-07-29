package com.snnsportmed.edgeapp.exception;

import com.snnsportmed.edgeapp.dto.response.MfaOptionResponse;
import lombok.Getter;
import org.springframework.util.StringUtils;

import java.util.List;

@Getter
public class MfaResendRateLimitedException extends RuntimeException {

    private static final String DEFAULT_MESSAGE =
            "Too many verification code requests. Please wait before trying again.";

    private final List<MfaOptionResponse> mfaOptions;

    public MfaResendRateLimitedException(List<MfaOptionResponse> mfaOptions) {
        this(mfaOptions, null);
    }

    public MfaResendRateLimitedException(List<MfaOptionResponse> mfaOptions, String message) {
        super(StringUtils.hasText(message) ? message : DEFAULT_MESSAGE);
        this.mfaOptions = List.copyOf(mfaOptions);
    }
}
