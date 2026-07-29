package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.exception.InvalidMetadataException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class FileUploadValidationSupportTest {

    @Test
    void validateBearerPresent_missingHeader_throwsInvalidMetadata() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        assertThatThrownBy(() -> FileUploadValidationSupport.validateBearerPresent(req))
                .isInstanceOf(InvalidMetadataException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_METADATA");
    }

    @Test
    void validateBearerPresent_blankBearer_throwsInvalidMetadata() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, FileUploadConstants.BEARER_PREFIX + "   ");
        assertThatThrownBy(() -> FileUploadValidationSupport.validateBearerPresent(req))
                .isInstanceOf(InvalidMetadataException.class);
    }

    @Test
    void validateBearerPresent_validBearer_ok() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer cognito-jwt-example");
        FileUploadValidationSupport.validateBearerPresent(req);
    }
}
