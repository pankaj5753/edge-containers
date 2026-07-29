package com.snnsportmed.edgeapp.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TargetServiceTypeTest {

    @Test
    void fromCode_returnsMatchingEnum() {
        assertThat(TargetServiceType.fromCode(0)).isEqualTo(TargetServiceType.LOCAL);
        assertThat(TargetServiceType.fromCode(1)).isEqualTo(TargetServiceType.CLOUD);
        assertThat(TargetServiceType.fromCode(2)).isEqualTo(TargetServiceType.PACS);
    }

    @Test
    void fromCode_rejectsUnknownCode() {
        assertThatThrownBy(() -> TargetServiceType.fromCode(99))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid target_service code");
    }

    @Test
    void getCode_matchesPersistenceCodes() {
        assertThat(TargetServiceType.LOCAL.getCode()).isZero();
        assertThat(TargetServiceType.CLOUD.getCode()).isEqualTo(1);
        assertThat(TargetServiceType.PACS.getCode()).isEqualTo(2);
    }
}
