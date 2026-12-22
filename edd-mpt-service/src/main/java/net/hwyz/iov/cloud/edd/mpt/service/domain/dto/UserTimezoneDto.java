package net.hwyz.iov.cloud.edd.mpt.service.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 账号时区偏好保存入参（EDD-MPT-DSN-CR-004）。
 *
 * @author hwyz_leo
 */
@Data
public class UserTimezoneDto {

    /**
     * 时区偏好（IANA，如 Asia/Shanghai、America/New_York、UTC）
     */
    @NotBlank(message = "{validation.timezone.notBlank}")
    @Size(max = 64, message = "{validation.timezone.size}")
    private String timezone;
}
