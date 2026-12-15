package net.hwyz.iov.cloud.edd.mpt.service.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 账号语言偏好保存入参（EDD-MPT-DSN-CR-003）。
 *
 * @author hwyz_leo
 */
@Data
public class UserLangDto {

    /**
     * 语言偏好（BCP 47）：zh-CN / en-US
     */
    @NotBlank(message = "{validation.lang.notBlank}")
    @Pattern(regexp = "zh-CN|en-US", message = "{validation.lang.pattern}")
    private String lang;
}
