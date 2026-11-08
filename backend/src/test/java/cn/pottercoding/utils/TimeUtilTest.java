package cn.pottercoding.utils;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class TimeUtilTest {

    @Test
    void toIsoString_outputsIsoWithOffset() {
        LocalDateTime dateTime = LocalDateTime.of(2026, 11, 8, 22, 57, 55, 360_000_000);

        String iso = TimeUtil.toIsoString(dateTime);

        assertThat(iso).startsWith("2026-11-08T22:57:55.36");
        assertThat(OffsetDateTime.parse(iso).toLocalDateTime()).isEqualTo(dateTime);
    }

    @Test
    void fromIso_andToIsoString_keepSameInstant() {
        InstantHolder holder = new InstantHolder("2026-11-08T14:57:55.360+08:00");

        LocalDateTime local = TimeUtil.fromIso(holder.iso);
        String back = TimeUtil.toIsoString(local);

        assertThat(OffsetDateTime.parse(back).toInstant())
                .isEqualTo(OffsetDateTime.parse(holder.iso).toInstant());
    }

    @Test
    void nullValues_areSafe() {
        assertThat(TimeUtil.toIsoString(null)).isNull();
        assertThat(TimeUtil.fromIso(null)).isNull();
    }

    @Test
    void nowIso_isParseable() {
        assertThat(OffsetDateTime.parse(TimeUtil.nowIso())).isNotNull();
    }

    /**
     * 避免测试方法里出现魔法字符串的简单载体
     */
    private record InstantHolder(String iso) {
    }
}
