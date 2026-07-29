package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Response after a successful upload initiation")
public class FileUploadInitiateResponse {

    @JsonProperty("upload_id")
    @Schema(description = "Unique upload identifier (UUID)", example = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")
    private String uploadid;

    @JsonProperty("status")
    @Schema(description = "Upload row status", example = "initiated")
    private String status;

    @JsonProperty("strategy")
    @Schema(description = "Transfer strategy", example = "chunked", allowableValues = {"single", "chunked"})
    private String strategy;

    @JsonProperty("chunk_size_bytes")
    @Schema(description = "Configured chunk size when strategy is chunked")
    private Long chunkSizeBytes;

    @JsonProperty("total_chunks")
    @Schema(description = "Total chunks the client must send when strategy is chunked")
    private Integer totalChunks;

}
