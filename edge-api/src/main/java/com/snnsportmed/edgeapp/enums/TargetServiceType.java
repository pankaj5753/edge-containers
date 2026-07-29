package com.snnsportmed.edgeapp.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Getter
public enum TargetServiceType {
    /** Persisted as {@code 0} in {@code external_upload_required}. */
    LOCAL(0),
    /** Persisted as {@code 1}. */
    CLOUD(1),
    /** Persisted as {@code 2}. */
    PACS(2);

    /** DB persistence code (not {@link Enum#ordinal()}). */
    private final int code;

    TargetServiceType(int code) {
        this.code = code;
    }

    private static final Map<Integer, TargetServiceType> BY_CODE =
            Stream.of(values()).collect(Collectors.toUnmodifiableMap(TargetServiceType::getCode, Function.identity()));

    /** Payload: {@code local}, {@code cloud}, {@code pacs} (case-insensitive). */
    public static TargetServiceType from(String value) {
        return Arrays.stream(values())
                .filter(v -> v.name().equalsIgnoreCase(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid target_service: " + value));
    }

    /** Resolves persisted TINYINT code when reading entities or jobs. */
    public static TargetServiceType fromCode(int code) {
        TargetServiceType resolved = BY_CODE.get(code);
        if (resolved == null) {
            throw new IllegalArgumentException("Invalid target_service code: " + code);
        }
        return resolved;
    }
}
