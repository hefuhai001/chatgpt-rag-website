package cn.pottercoding.utils;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * 数据库时间（LocalDateTime）与对外 ISO-8601 字符串之间的转换。
 * 对外统一暴露带时区的 ISO 字符串，入库时按 JVM 时区（Asia/Shanghai）存为 DATETIME。
 */
public final class TimeUtil {

    private TimeUtil() {
    }

    public static String toIsoString(LocalDateTime dateTime) {
        if (dateTime == null) {
            return null;
        }
        return dateTime.atZone(ZoneId.systemDefault()).toOffsetDateTime().toString();
    }

    public static LocalDateTime fromIso(String isoDateTime) {
        if (isoDateTime == null) {
            return null;
        }
        return OffsetDateTime.parse(isoDateTime)
                .atZoneSameInstant(ZoneId.systemDefault())
                .toLocalDateTime();
    }

    public static String nowIso() {
        return OffsetDateTime.now().toString();
    }
}
