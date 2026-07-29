package com.snnsportmed.edgeapp.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Declared {@code file_type} on upload initiate. Allowed filename extensions per wire value are configured via env
 * ({@code FILE_UPLOAD_IMAGE_EXTENSIONS}, {@code FILE_UPLOAD_VIDEO_EXTENSIONS}, etc.) and bound under
 * {@code edge.fileuploadproperties.*} in
 * {@link com.snnsportmed.edgeapp.config.EdgeProperties.FileUploadProperties}.
 */
public enum UploadFileType {
    IMAGE("image"),
    VIDEO("video"),
    LOG("log"),
    DICOM("dicom"),
    AUDIO("audio"),
    DOCUMENT("document"),
    OTHER("other");

    private final String value;

    UploadFileType(String value) {
        this.value = value;
    }

    @JsonValue
    public String getValue() {
        return value;
    }

    @JsonCreator
    public static UploadFileType fromValue(String value) {
        for (UploadFileType t : values()) {
            if (t.value.equals(value)) {
                return t;
            }
        }
        throw new IllegalArgumentException("Unknown file_type: " + value);
    }
}
