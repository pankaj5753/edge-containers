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
@Schema(description = "Response after a successful chunk PUT receive")
public class FileUploadChunkReceivedResponse {

    @JsonProperty("upload_id")
    private String uploadId;

    @JsonProperty("chunk_number")
    private int chunkNumber;

    @JsonProperty("chunks_received")
    private int chunksReceived;

    @JsonProperty("total_chunks")
    private int totalChunks;

    @JsonProperty("status")
    @Schema(
            description = "Upload row status after this chunk",
            example = "receiving",
            allowableValues = {"receiving", "received"})
    private String status;
}
