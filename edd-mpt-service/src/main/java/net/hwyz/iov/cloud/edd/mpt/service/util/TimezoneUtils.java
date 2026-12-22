package net.hwyz.iov.cloud.edd.mpt.service.util;

import java.time.ZoneId;
import java.util.Set;

/**
 * 门户时区偏好校验工具（EDD-MPT-DSN-CR-004）。
 * <p>
 * 时区偏好使用 IANA 时区标识（如 Asia/Shanghai、UTC），拒绝空值与一般偏移量表达式。
 * 后端不做时区换算，仅持久化账号偏好；时间契约沿用 X-Timezone（默认 Asia/Shanghai）。
 * </p>
 *
 * @author hwyz_leo
 */
public final class TimezoneUtils {

    /**
     * 后端默认时区（与既有时间契约一致）
     */
    public static final String DEFAULT_TIMEZONE = "Asia/Shanghai";

    public static final int MAX_LENGTH = 64;

    private static final Set<String> AVAILABLE_ZONES = ZoneId.getAvailableZoneIds();

    private TimezoneUtils() {
    }

    /**
     * 是否为合法 IANA 时区标识。
     */
    public static boolean isValidTimezone(String timezone) {
        if (timezone == null || timezone.isEmpty() || timezone.length() > MAX_LENGTH) {
            return false;
        }
        if (!timezone.equals(timezone.trim())) {
            return false;
        }
        return "UTC".equals(timezone) || AVAILABLE_ZONES.contains(timezone);
    }
}
