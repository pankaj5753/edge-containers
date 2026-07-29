package com.snnsportmed.edgeapp.exception;

import com.snnsportmed.edgeapp.dto.response.MfaOptionResponse;
import lombok.Getter;

import java.util.List;

@Getter
public class MfaDeliveryFailedException extends RuntimeException {

    private final List<MfaOptionResponse> mfaOptions;

    public MfaDeliveryFailedException(List<MfaOptionResponse> mfaOptions) {
        super("Could not send verification code. Try a different method.");
        this.mfaOptions = List.copyOf(mfaOptions);
    }
}
