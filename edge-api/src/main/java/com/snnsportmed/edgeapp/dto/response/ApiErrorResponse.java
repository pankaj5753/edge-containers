package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Generic API error envelope (malformed JSON, unsupported media type, or non-auth upload errors)")
public class ApiErrorResponse {

    @Schema(description = "HTTP status code", example = "400")
    private int status;

    @JsonProperty("error_code")
    @Schema(description = "Machine-readable error code", example = "BAD_REQUEST_BODY")
    private String errorcode;

    @Schema(description = "Human-readable error message")
    private String message;

    @JsonProperty("upload_status")
    @Schema(
            description = "Persisted upload row status when present on non-auth error bodies; "
                    + "most upload business errors use StructuredAuthErrorResponse instead",
            example = "failed")
    private String uploadStatus;
}
