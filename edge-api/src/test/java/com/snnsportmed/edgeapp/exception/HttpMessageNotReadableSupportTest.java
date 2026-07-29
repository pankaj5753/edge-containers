package com.snnsportmed.edgeapp.exception;

import com.snnsportmed.edgeapp.dto.request.MfaChallengeRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;

import static org.assertj.core.api.Assertions.assertThat;

class HttpMessageNotReadableSupportTest {

    private final MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();

    @Test
    void isInvalidMfaChallengeResendField_detectsNonBooleanString() throws Exception {
        HttpMessageNotReadableException ex =
                readFailure("{\"session_id\":\"edge-sess-1\",\"mfa_method\":\"sms\",\"resend\":\"tru\"}");

        assertThat(HttpMessageNotReadableSupport.isInvalidMfaChallengeResendField(ex)).isTrue();
    }

    @Test
    void isInvalidMfaChallengeResendField_ignoresMalformedJson() {
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException("not json", (Throwable) null, null);

        assertThat(HttpMessageNotReadableSupport.isInvalidMfaChallengeResendField(ex)).isFalse();
    }

    private HttpMessageNotReadableException readFailure(String json) throws Exception {
        try {
            converter.read(MfaChallengeRequest.class, new org.springframework.mock.http.MockHttpInputMessage(
                    json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            throw new AssertionError("expected read to fail");
        } catch (HttpMessageNotReadableException ex) {
            return ex;
        }
    }
}
