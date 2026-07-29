package com.snnsportmed.edgeapp.client;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Part ETag submitted when completing a multipart upload. */
public record PresignedUrlCompletePart(
        @JsonProperty("part_number") int partNumber, @JsonProperty("etag") String etag) {}
