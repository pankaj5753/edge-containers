package com.snnsportmed.edgeapp.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Metadata required to initiate a file upload")
public class FileUploadInitiateRequest {

    @JsonProperty("procedure_id")
    @Schema(description = "Procedure id when target_file_path contains {procedureid}", example = "100")
    private Long procedureid;

    @NotBlank(message = "file_type is required")
    @JsonProperty("file_type")
    @Schema(description = "Configured file type (e.g. video, dicom, log)", example = "video")
    private String filetype;

    @NotBlank(message = "file_name is required")
    @JsonProperty("file_name")
    @Schema(description = "Single filename with extension (no path separators)", example = "clip.mp4")
    private String filename;

    @NotNull(message = "file_size_bytes is required")
    @Positive(message = "file_size_bytes must be greater than 0")
    @JsonProperty("file_size_bytes")
    @Schema(description = "Declared file size in bytes", example = "52428800")
    private Long filesizebytes;

    @NotBlank(message = "content_hash is required")
    @Pattern(
            regexp = FileUploadConstants.FULL_CONTENT_HASH_REGEX,
            message = FileUploadConstants.MSG_INVALID_CONTENT_HASH
    )
    @JsonProperty("content_hash")
    @Schema(description = "SHA-256 digest in format sha256:<64 hex characters>")
    private String contenthash;

    @NotBlank(message = "target_file_path is required")
    @JsonProperty("target_file_path")
    @Schema(description = "Allowed path template with placeholders {uploadid}, {procedureid}, {key}")
    private String targetfilepath;

    @NotBlank(message = "initiated_by is required")
    @JsonProperty("initiated_by")
    @Schema(description = "Device that initiated the upload", example = "tablet", allowableValues = {"tablet", "ccu"})
    private String initiatedby;

}
