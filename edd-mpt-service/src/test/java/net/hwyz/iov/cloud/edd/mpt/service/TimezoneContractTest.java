package net.hwyz.iov.cloud.edd.mpt.service;

import net.hwyz.iov.cloud.edd.mpt.api.domain.SysUser;
import net.hwyz.iov.cloud.edd.mpt.api.model.LoginUser;
import net.hwyz.iov.cloud.edd.mpt.service.controller.SysProfileController;
import net.hwyz.iov.cloud.edd.mpt.service.domain.dto.UserTimezoneDto;
import net.hwyz.iov.cloud.edd.mpt.service.service.ISysUserService;
import net.hwyz.iov.cloud.edd.mpt.service.util.TimezoneUtils;
import net.hwyz.iov.cloud.framework.common.bean.AjaxResult;
import net.hwyz.iov.cloud.framework.common.constant.SecurityConstants;
import net.hwyz.iov.cloud.framework.security.service.TokenService;
import net.hwyz.iov.cloud.framework.web.context.SecurityContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 门户时区切换契约与行为测试（EDD-MPT-DSN-CR-004）。
 * <p>
 * 覆盖：Flyway V34、模型字段、Mapper 绑定、IANA 时区校验、
 * profile 保存时区偏好（独立接口与复用接口）、消息 key 双语齐备。
 * </p>
 *
 * @author hwyz_leo
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("EDD-MPT-DSN-CR-004 门户时区切换契约")
class TimezoneContractTest {

    @Mock
    private ISysUserService userService;

    @Mock
    private TokenService tokenService;

    @AfterEach
    void cleanup() {
        SecurityContextHolder.remove();
    }

    @Test
    @DisplayName("Flyway V34 新增 sys_user.timezone 可空列（未设置由前端判定并回写）")
    void flywayAddsTimezoneColumn() throws IOException {
        String sql = readClasspath("/db/migration/V34__sys_user_timezone.sql");
        assertThat(sql).contains("ADD COLUMN `timezone` VARCHAR(64) DEFAULT NULL");
        assertThat(sql).contains("AFTER `lang`");
        assertThat(sql).doesNotContain("NOT NULL");
    }

    @Test
    @DisplayName("模型与 Mapper 暴露 timezone 绑定与更新语句")
    void modelAndMapperExposeTimezone() throws IOException {
        assertThat(fieldNames(SysUser.class)).contains("timezone");

        String xml = readClasspath("/mappers/SysUserMapper.xml");
        assertThat(xml).contains("column=\"timezone\"");
        assertThat(xml).contains("u.timezone");
        assertThat(xml).contains("updateUserTimezone");
        assertThat(xml).contains("timezone = #{timezone}");
        assertThat(xml).contains("set timezone = #{timezone} where user_name = #{userName} and del_flag = '0'");
        // 新增用户未设置偏好时不下发默认值，保持 NULL 供首次登录按浏览器时区判定
        assertThat(xml).contains("<if test=\"timezone != null and timezone != ''\">timezone,</if>");
    }

    @Test
    @DisplayName("IANA 时区校验：常用时区与 UTC 合法，非法/偏移量/超长/空白拒绝")
    void validatesIanaTimezone() {
        assertThat(TimezoneUtils.isValidTimezone("Asia/Shanghai")).isTrue();
        assertThat(TimezoneUtils.isValidTimezone("UTC")).isTrue();
        assertThat(TimezoneUtils.isValidTimezone("America/New_York")).isTrue();
        assertThat(TimezoneUtils.isValidTimezone("Europe/London")).isTrue();

        assertThat(TimezoneUtils.isValidTimezone(null)).isFalse();
        assertThat(TimezoneUtils.isValidTimezone("")).isFalse();
        assertThat(TimezoneUtils.isValidTimezone("Mars/Phobos")).isFalse();
        assertThat(TimezoneUtils.isValidTimezone("+08:00")).isFalse();
        assertThat(TimezoneUtils.isValidTimezone(" Asia/Shanghai ")).isFalse();
        assertThat(TimezoneUtils.isValidTimezone("A".repeat(65))).isFalse();
    }

    @Test
    @DisplayName("保存时区偏好：合法时区写库并刷新会话")
    void savesTimezonePreference() {
        LoginUser loginUser = loginUser();
        SecurityContextHolder.set(SecurityConstants.LOGIN_USER, loginUser);
        when(userService.updateUserTimezone("admin", "America/New_York")).thenReturn(true);

        SysProfileController controller = new SysProfileController();
        ReflectionTestUtils.setField(controller, "userService", userService);
        ReflectionTestUtils.setField(controller, "tokenService", tokenService);
        UserTimezoneDto dto = new UserTimezoneDto();
        dto.setTimezone("America/New_York");
        AjaxResult result = controller.updateTimezone(dto);

        assertThat(result.get(AjaxResult.CODE_TAG)).isEqualTo(200);
        verify(userService).updateUserTimezone("admin", "America/New_York");
        verify(tokenService).setLoginUser(loginUser);
        assertThat(loginUser.getSysUser().getTimezone()).isEqualTo("America/New_York");
    }

    @Test
    @DisplayName("保存时区偏好：非法时区拒绝且不写库")
    void rejectsInvalidTimezone() {
        LoginUser loginUser = loginUser();
        SecurityContextHolder.set(SecurityConstants.LOGIN_USER, loginUser);

        SysProfileController controller = new SysProfileController();
        ReflectionTestUtils.setField(controller, "userService", userService);
        ReflectionTestUtils.setField(controller, "tokenService", tokenService);
        UserTimezoneDto dto = new UserTimezoneDto();
        dto.setTimezone("Mars/Phobos");
        AjaxResult result = controller.updateTimezone(dto);

        assertThat(result.get(AjaxResult.CODE_TAG)).isEqualTo(500);
        verify(userService, never()).updateUserTimezone(any(), any());
    }

    @Test
    @DisplayName("复用 profile 更新接口：可选 timezone 字段合法则保存，非法则拒绝")
    void updateProfileSupportsOptionalTimezone() {
        LoginUser loginUser = loginUser();
        SecurityContextHolder.set(SecurityConstants.LOGIN_USER, loginUser);
        when(userService.updateUserProfile(any())).thenReturn(true);

        SysProfileController controller = new SysProfileController();
        ReflectionTestUtils.setField(controller, "userService", userService);
        ReflectionTestUtils.setField(controller, "tokenService", tokenService);

        SysUser valid = new SysUser();
        valid.setTimezone("Asia/Tokyo");
        AjaxResult ok = controller.updateProfile(valid);
        assertThat(ok.get(AjaxResult.CODE_TAG)).isEqualTo(200);
        assertThat(loginUser.getSysUser().getTimezone()).isEqualTo("Asia/Tokyo");

        SysUser invalid = new SysUser();
        invalid.setTimezone("Not/AZone");
        AjaxResult fail = controller.updateProfile(invalid);
        assertThat(fail.get(AjaxResult.CODE_TAG)).isEqualTo(500);
    }

    @Test
    @DisplayName("消息语言包：中英文均包含时区校验与保存失败 key")
    void messageBundlesContainTimezoneKeys() {
        ResourceBundle zh = ResourceBundle.getBundle("mpt-messages", Locale.SIMPLIFIED_CHINESE);
        ResourceBundle en = ResourceBundle.getBundle("mpt-messages", Locale.US);
        assertThat(zh.getString("validation.timezone.notBlank")).isEqualTo("时区偏好不能为空");
        assertThat(en.getString("validation.timezone.notBlank")).isEqualTo("Timezone preference is required");
        assertThat(en.getString("mpt.profile.timezone.unsupported")).contains("IANA timezone");
        assertThat(zh.getString("mpt.profile.timezone.error")).contains("保存时区偏好异常");
    }

    private LoginUser loginUser() {
        LoginUser loginUser = new LoginUser();
        loginUser.setUserid(1L);
        loginUser.setUsername("admin");
        SysUser user = new SysUser();
        user.setUserName("admin");
        user.setLang("zh-CN");
        loginUser.setSysUser(user);
        return loginUser;
    }

    private List<String> fieldNames(Class<?> type) {
        List<String> names = new ArrayList<>();
        for (Field field : type.getDeclaredFields()) {
            if (!field.isSynthetic() && !java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                names.add(field.getName());
            }
        }
        return names;
    }

    private String readClasspath(String path) throws IOException {
        try (InputStream in = TimezoneContractTest.class.getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
