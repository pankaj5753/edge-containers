package com.snnsportmed.edgeapp.exception;

import com.snnsportmed.edgeapp.dto.response.MfaOptionResponse;
import lombok.Getter;

import java.util.List;

@Getter
public class InvalidMfaMethodException extends RuntimeException {

    private final List<MfaOptionResponse> mfaOptions;

    public InvalidMfaMethodException(List<MfaOptionResponse> mfaOptions) {
        super("Selected MFA method is not available for this user.");
        this.mfaOptions = List.copyOf(mfaOptions);
    }
}
