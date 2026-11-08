package cn.pottercoding.utils;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * JDBC 时间字段与对外 ISO-8601 字符串之间的转换。
 * 对外统一暴露带时区的 ISO 字符串，入库时按数据库时区（serverTimezone）存为 DATETIME。
 */
public final class JdbcTimeUtil {

    private JdbcTimeUtil() {
    }

    public static Timestamp toTimestamp(String isoDateTime) {
        return isoDateTime == null ? null : Timestamp.from(OffsetDateTime.parse(isoDateTime).toInstant());
    }

    public static String toIsoString(Timestamp timestamp) {
        if (timestamp == null) {
            return null;
        }
        return timestamp.toInstant()
                .atZone(ZoneId.systemDefault())
                .toOffsetDateTime()
                .toString();
    }

    public static String nowIso() {
        return OffsetDateTime.now().toString();
    }
}
