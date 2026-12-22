package net.hwyz.iov.cloud.edd.mpt.service.controller;

import jakarta.validation.Valid;
import net.hwyz.iov.cloud.framework.audit.annotation.Log;
import net.hwyz.iov.cloud.framework.audit.enums.BusinessType;
import net.hwyz.iov.cloud.framework.common.util.StrUtil;
import net.hwyz.iov.cloud.framework.web.controller.BaseController;
import net.hwyz.iov.cloud.framework.common.bean.AjaxResult;
import net.hwyz.iov.cloud.framework.security.service.TokenService;
import net.hwyz.iov.cloud.framework.security.util.SecurityUtils;
import net.hwyz.iov.cloud.edd.mpt.api.domain.SysPwd;
import net.hwyz.iov.cloud.edd.mpt.api.domain.SysUser;
import net.hwyz.iov.cloud.edd.mpt.api.model.LoginUser;
import net.hwyz.iov.cloud.edd.mpt.service.domain.dto.AvatarUploadCompleteDto;
import net.hwyz.iov.cloud.edd.mpt.service.domain.dto.UserLangDto;
import net.hwyz.iov.cloud.edd.mpt.service.domain.dto.UserTimezoneDto;
import net.hwyz.iov.cloud.edd.mpt.service.domain.dto.AvatarUploadTicketDto;
import net.hwyz.iov.cloud.edd.mpt.service.domain.vo.AvatarUploadCompleteVo;
import net.hwyz.iov.cloud.edd.mpt.service.service.IProfileAvatarService;
import net.hwyz.iov.cloud.edd.mpt.service.util.I18nLocaleUtils;
import net.hwyz.iov.cloud.edd.mpt.service.util.TimezoneUtils;
import net.hwyz.iov.cloud.edd.mpt.service.service.ISysUserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import net.hwyz.iov.cloud.framework.web.i18n.MessageUtils;

/**
 * 个人信息 业务处理
 *
 * @author hwyz_leo
 */
@RestController
@RequestMapping("/user/profile")
public class SysProfileController extends BaseController {
    @Autowired
    private ISysUserService userService;

    @Autowired
    private IProfileAvatarService profileAvatarService;

    @Autowired
    private TokenService tokenService;

    /**
     * 个人信息
     */
    @GetMapping
    public AjaxResult profile() {
        String username = SecurityUtils.getUsername();
        SysUser user = userService.selectUserByUserName(username);
        AjaxResult ajax = AjaxResult.success(user);
        ajax.put("roleGroup", userService.selectUserRoleGroup(username));
        ajax.put("postGroup", userService.selectUserPostGroup(username));
        return ajax;
    }

    /**
     * 修改用户
     */
    @Log(title = "个人信息", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult updateProfile(@RequestBody SysUser user) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        SysUser currentUser = loginUser.getSysUser();
        currentUser.setNickName(user.getNickName());
        currentUser.setEmail(user.getEmail());
        currentUser.setPhonenumber(user.getPhonenumber());
        currentUser.setSex(user.getSex());
        // EDD-MPT-DSN-CR-003：复用 profile 更新接口保存语言偏好（可选字段）
        if (StrUtil.isNotEmpty(user.getLang())) {
            if (!I18nLocaleUtils.isSupportedLang(user.getLang())) {
                return error(MessageUtils.resolve("mpt.profile.lang.unsupported", "语言仅支持 zh-CN 或 en-US"));
            }
            currentUser.setLang(user.getLang());
        }
        // EDD-MPT-DSN-CR-004：复用 profile 更新接口保存时区偏好（可选字段）
        if (StrUtil.isNotEmpty(user.getTimezone())) {
            if (!TimezoneUtils.isValidTimezone(user.getTimezone())) {
                return error(MessageUtils.resolve("mpt.profile.timezone.unsupported", "时区仅支持 IANA 时区标识（如 Asia/Shanghai）"));
            }
            currentUser.setTimezone(user.getTimezone());
        }
        if (StrUtil.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(currentUser)) {
            return error(MessageUtils.resolve("mpt.profile.edit.phoneExists", "修改用户'" + loginUser.getUsername() + "'失败，手机号码已存在", loginUser.getUsername()));
        }
        if (StrUtil.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(currentUser)) {
            return error(MessageUtils.resolve("mpt.profile.edit.emailExists", "修改用户'" + loginUser.getUsername() + "'失败，邮箱账号已存在", loginUser.getUsername()));
        }
        if (userService.updateUserProfile(currentUser)) {
            // 更新缓存用户信息
            tokenService.setLoginUser(loginUser);
            return success();
        }
        return error(MessageUtils.resolve("mpt.profile.edit.error", "修改个人信息异常，请联系管理员"));
    }

    /**
     * 保存账号语言偏好（EDD-MPT-DSN-CR-003）
     */
    @PutMapping("/lang")
    public AjaxResult updateLang(@Valid @RequestBody UserLangDto dto) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (!userService.updateUserLang(loginUser.getUsername(), dto.getLang())) {
            return error(MessageUtils.resolve("mpt.profile.lang.error", "保存语言偏好异常，请联系管理员"));
        }
        loginUser.getSysUser().setLang(dto.getLang());
        tokenService.setLoginUser(loginUser);
        return success();
    }

    /**
     * 保存账号时区偏好（EDD-MPT-DSN-CR-004）
     */
    @PutMapping("/timezone")
    public AjaxResult updateTimezone(@Valid @RequestBody UserTimezoneDto dto) {
        if (!TimezoneUtils.isValidTimezone(dto.getTimezone())) {
            return error(MessageUtils.resolve("mpt.profile.timezone.unsupported", "时区仅支持 IANA 时区标识（如 Asia/Shanghai）"));
        }
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (!userService.updateUserTimezone(loginUser.getUsername(), dto.getTimezone())) {
            return error(MessageUtils.resolve("mpt.profile.timezone.error", "保存时区偏好异常，请联系管理员"));
        }
        loginUser.getSysUser().setTimezone(dto.getTimezone());
        tokenService.setLoginUser(loginUser);
        return success();
    }

    /**
     * 重置密码
     */
    @Log(title = "个人信息", businessType = BusinessType.UPDATE)
    @PutMapping("/updatePwd")
    public AjaxResult updatePwd(@RequestBody SysPwd pwd) {
        String username = SecurityUtils.getUsername();
        SysUser user = userService.selectUserByUserName(username);
        String password = user.getPassword();
        if (!SecurityUtils.matchesPassword(pwd.getOldPassword(), password)) {
            return error(MessageUtils.resolve("mpt.profile.pwd.oldWrong", "修改密码失败，旧密码错误"));
        }
        String newPassword = pwd.getNewPassword();
        if (SecurityUtils.matchesPassword(newPassword, password)) {
            return error(MessageUtils.resolve("mpt.profile.pwd.same", "新密码不能与旧密码相同"));
        }
        newPassword = SecurityUtils.encryptPassword(newPassword);
        if (userService.resetUserPwd(username, newPassword) > 0) {
            // 更新缓存用户密码
            LoginUser loginUser = SecurityUtils.getLoginUser();
            loginUser.getSysUser().setPassword(newPassword);
            tokenService.setLoginUser(loginUser);
            return success();
        }
        return error(MessageUtils.resolve("mpt.profile.pwd.error", "修改密码异常，请联系管理员"));
    }

    /**
     * 申请头像上传凭证（EDD-MPT-DSN-CR-001 §5.1）
     */
    @PostMapping("/avatar/tickets")
    public AjaxResult createAvatarTicket(@Valid @RequestBody AvatarUploadTicketDto dto) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        return AjaxResult.success(profileAvatarService.generateTicket(dto, loginUser.getUserid()));
    }

    /**
     * 完成头像上传确认（EDD-MPT-DSN-CR-001 §5.2）
     */
    @Log(title = "用户头像", businessType = BusinessType.UPDATE)
    @PostMapping("/avatar/tickets/{objectId}/complete")
    public AjaxResult completeAvatarUpload(@PathVariable String objectId,
                                           @Valid @RequestBody AvatarUploadCompleteDto dto) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        AvatarUploadCompleteVo vo = profileAvatarService.complete(objectId, dto.getUploadToken(),
                loginUser.getUserid(), loginUser.getUsername());
        // 更新缓存用户头像，保证个人中心与顶部导航立即生效
        loginUser.getSysUser().setAvatar(vo.getImgUrl());
        tokenService.setLoginUser(loginUser);
        return AjaxResult.success(vo);
    }
}
