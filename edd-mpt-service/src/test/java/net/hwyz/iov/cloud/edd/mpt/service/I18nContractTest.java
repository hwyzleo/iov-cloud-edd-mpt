package net.hwyz.iov.cloud.edd.mpt.service;

import net.hwyz.iov.cloud.edd.mpt.api.domain.SysDictData;
import net.hwyz.iov.cloud.edd.mpt.api.domain.SysUser;
import net.hwyz.iov.cloud.edd.mpt.api.model.LoginUser;
import net.hwyz.iov.cloud.edd.mpt.service.controller.SysDictDataController;
import net.hwyz.iov.cloud.edd.mpt.service.controller.SysMenuController;
import net.hwyz.iov.cloud.edd.mpt.service.controller.SysProfileController;
import net.hwyz.iov.cloud.edd.mpt.service.domain.SysMenu;
import net.hwyz.iov.cloud.edd.mpt.service.domain.dto.UserLangDto;
import net.hwyz.iov.cloud.edd.mpt.service.domain.vo.RouterVo;
import net.hwyz.iov.cloud.edd.mpt.service.service.ISysDictTypeService;
import net.hwyz.iov.cloud.edd.mpt.service.service.ISysMenuService;
import net.hwyz.iov.cloud.edd.mpt.service.service.ISysUserService;
import net.hwyz.iov.cloud.edd.mpt.service.util.I18nLocaleUtils;
import net.hwyz.iov.cloud.framework.common.constant.SecurityConstants;
import net.hwyz.iov.cloud.framework.security.service.TokenService;
import net.hwyz.iov.cloud.framework.web.context.SecurityContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 门户多语言契约与行为测试（EDD-MPT-DSN-CR-003）。
 * <p>
 * 覆盖：Flyway V32、模型字段、Mapper 绑定、菜单/字典按语言返回与缺省回退、
 * 字典缓存不被污染、语言偏好接口与语言包 key。
 * </p>
 *
 * @author hwyz_leo
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("EDD-MPT-DSN-CR-003 门户多语言契约")
class I18nContractTest {

    @Mock
    private ISysMenuService menuService;

    @Mock
    private ISysDictTypeService dictTypeService;

    @Mock
    private ISysUserService userService;

    @Mock
    private TokenService tokenService;

    @AfterEach
    void cleanup() {
        LocaleContextHolder.resetLocaleContext();
        SecurityContextHolder.remove();
    }

    @Test
    @DisplayName("Flyway V32 新增 sys_user.lang、sys_menu.menu_name_en、sys_dict_data.dict_label_en")
    void flywayAddsI18nColumns() throws IOException {
        String sql = readClasspath("/db/migration/V32__i18n_columns.sql");
        assertThat(sql).contains("ADD COLUMN `lang` VARCHAR(10) NOT NULL DEFAULT 'zh-CN'");
        assertThat(sql).contains("ADD COLUMN `menu_name_en` VARCHAR(50) DEFAULT NULL");
        assertThat(sql).contains("ADD COLUMN `dict_label_en` VARCHAR(100) DEFAULT NULL");
    }

    @Test
    @DisplayName("Flyway V33 回填全部目录/菜单与字典英文翻译（幂等）")
    void flywayBackfillsMenuAndDictTranslations() throws IOException {
        String sql = readClasspath("/db/migration/V33__i18n_backfill_menus_dicts.sql");
        assertThat(sql).contains("UPDATE `sys_menu` SET `menu_name_en` = 'Master Data Management' WHERE `menu_name` = '主数据管理'");
        assertThat(sql).contains("UPDATE `sys_menu` SET `menu_name_en` = 'Inbound Management' WHERE `menu_name` = '入库管理'");
        assertThat(sql).contains("UPDATE `sys_menu` SET `menu_name_en` = 'Campaign Management' WHERE `menu_name` = '活动管理'");
        assertThat(sql).contains("UPDATE `sys_dict_data` SET `dict_label_en` = 'Order Locked, Production Scheduled' WHERE `dict_label` = '已锁单，安排生产'");
        assertThat(sql).contains("UPDATE `sys_dict_data` SET `dict_label_en` = 'In Transit' WHERE `dict_label` = '运输中'");
        // 幂等：仅当英文为空时更新
        assertThat(sql).doesNotContain("menu_name_en` = 'Master Data Management' WHERE `menu_name` = '主数据管理';");
    }

    @Test
    @DisplayName("模型与 Mapper 暴露 lang/menuNameEn/dictLabelEn 绑定")
    void modelsAndMappersExposeI18nColumns() throws IOException {
        assertThat(fieldNames(SysUser.class)).contains("lang");
        assertThat(fieldNames(SysMenu.class)).contains("menuNameEn");
        assertThat(fieldNames(SysDictData.class)).contains("dictLabelEn");

        String userXml = readClasspath("/mappers/SysUserMapper.xml");
        assertThat(userXml).contains("column=\"lang\"", "u.lang", "updateUserLang", "lang = #{lang}");
        String menuXml = readClasspath("/mappers/SysMenuMapper.xml");
        assertThat(menuXml).contains("column=\"menu_name_en\"", "menu_name_en = #{menuNameEn}", "#{menuNameEn}");
        String dictXml = readClasspath("/mappers/SysDictDataMapper.xml");
        assertThat(dictXml).contains("column=\"dict_label_en\"", "dict_label_en = #{dictLabelEn}", "#{dictLabelEn}");
    }

    @Test
    @DisplayName("getRouters：en-US 返回英文菜单名，英文为空回退中文；zh-CN 返回中文")
    void getRoutersLocalizesMenuName() throws Exception {
        SysMenu child = menu(2L, "用户管理", "User Management");
        SysMenu root = menu(1L, "系统管理", null);
        root.setChildren(new ArrayList<>(List.of(child)));
        when(menuService.selectMenuTreeByUserId(any())).thenReturn(new ArrayList<>(List.of(root)));
        when(menuService.buildMenus(any())).thenAnswer(inv -> {
            List<SysMenu> menus = inv.getArgument(0);
            List<RouterVo> routers = new ArrayList<>();
            for (SysMenu m : menus) {
                RouterVo vo = new RouterVo();
                vo.setName(m.getMenuName());
                routers.add(vo);
            }
            return routers;
        });
        SecurityContextHolder.set(SecurityConstants.LOGIN_USER, loginUser());

        SysMenuController controller = new SysMenuController();
        ReflectionTestUtils.setField(controller, "menuService", menuService);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        mockMvc.perform(get("/menu/getRouters").header("Accept-Language", "en-US"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("系统管理"));
        // 英文子菜单名在 buildMenus 前已被本地化
        SysMenu localizedRoot = new SysMenu();
        localizedRoot.setMenuName("系统管理");
        localizedRoot.setMenuNameEn(null);
        localizedRoot.setChildren(new ArrayList<>(List.of(child)));
        LocaleContextHolder.setLocale(Locale.US);
        I18nLocaleUtils.localizeMenuTree(List.of(localizedRoot));
        assertThat(localizedRoot.getMenuName()).isEqualTo("系统管理");
        assertThat(localizedRoot.getChildren().get(0).getMenuName()).isEqualTo("User Management");

        LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
        SysMenu zhRoot = menu(1L, "系统管理", null);
        zhRoot.setChildren(new ArrayList<>(List.of(menu(2L, "用户管理", "User Management"))));
        I18nLocaleUtils.localizeMenuTree(List.of(zhRoot));
        assertThat(zhRoot.getChildren().get(0).getMenuName()).isEqualTo("用户管理");
    }

    @Test
    @DisplayName("字典运行时接口：en-US 返回英文标签，缺省回退中文，且不改写缓存对象")
    void dictTypeLocalizesWithoutMutatingCache() throws Exception {
        SysDictData normal = dict("0", "正常", "Normal");
        SysDictData unknown = dict("9", "未知项", null);
        when(dictTypeService.selectDictDataByType("sys_normal_disable"))
                .thenReturn(new ArrayList<>(List.of(normal, unknown)));

        SysDictDataController controller = new SysDictDataController();
        ReflectionTestUtils.setField(controller, "dictTypeService", dictTypeService);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        mockMvc.perform(get("/dict/data/type/sys_normal_disable").header("Accept-Language", "en-US"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].dictLabel").value("Normal"))
                .andExpect(jsonPath("$.data[1].dictLabel").value("未知项"));

        mockMvc.perform(get("/dict/data/type/sys_normal_disable").header("Accept-Language", "zh-CN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].dictLabel").value("正常"));
        // 缓存/原对象标签保持中文
        assertThat(normal.getDictLabel()).isEqualTo("正常");
        assertThat(normal.getDictLabelEn()).isEqualTo("Normal");
    }

    @Test
    @DisplayName("语言偏好：支持中文/英文，保存后更新数据库与会话")
    void savesLanguagePreference() {
        assertThat(I18nLocaleUtils.isSupportedLang("zh-CN")).isTrue();
        assertThat(I18nLocaleUtils.isSupportedLang("en-US")).isTrue();
        assertThat(I18nLocaleUtils.isSupportedLang("fr-FR")).isFalse();

        LoginUser loginUser = loginUser();
        SecurityContextHolder.set(SecurityConstants.LOGIN_USER, loginUser);
        when(userService.updateUserLang(eq("admin"), eq("en-US"))).thenReturn(true);

        SysProfileController controller = new SysProfileController();
        ReflectionTestUtils.setField(controller, "userService", userService);
        ReflectionTestUtils.setField(controller, "tokenService", tokenService);
        UserLangDto dto = new UserLangDto();
        dto.setLang("en-US");
        controller.updateLang(dto);

        verify(userService).updateUserLang("admin", "en-US");
        verify(tokenService).setLoginUser(loginUser);
        assertThat(loginUser.getSysUser().getLang()).isEqualTo("en-US");
    }

    @Test
    @DisplayName("消息语言包：中文/英文均包含多语言基础 key")
    void messageBundlesContainI18nKeys() {
        ResourceBundle zh = ResourceBundle.getBundle("mpt-messages", Locale.SIMPLIFIED_CHINESE);
        ResourceBundle en = ResourceBundle.getBundle("mpt-messages", Locale.US);
        assertThat(zh.getString("validation.lang.notBlank")).isEqualTo("语言偏好不能为空");
        assertThat(en.getString("validation.lang.notBlank")).isEqualTo("Language preference is required");
        assertThat(en.getString("mpt.menu.add.exists")).contains("Failed to add menu");
        assertThat(en.getString("error.100104")).contains("initial password");

        ResourceBundle fwZh = ResourceBundle.getBundle("messages", Locale.SIMPLIFIED_CHINESE);
        ResourceBundle fwEn = ResourceBundle.getBundle("messages", Locale.US);
        assertThat(fwZh.getString("common.success")).isEqualTo("操作成功");
        assertThat(fwEn.getString("common.success")).isEqualTo("Operation succeeded");
        // 缺失 key 触发标准 MissingResourceException（由 MessageUtils 回退中文兜底）
        assertThat(localeContainsKey(fwEn, "mpt.user.add.exists")).isFalse();
    }

    private static boolean localeContainsKey(ResourceBundle bundle, String key) {
        try {
            bundle.getString(key);
            return true;
        } catch (MissingResourceException e) {
            return false;
        }
    }

    private SysMenu menu(Long id, String zh, String en) {
        SysMenu menu = new SysMenu();
        menu.setMenuId(id);
        menu.setMenuName(zh);
        menu.setMenuNameEn(en);
        return menu;
    }

    private SysDictData dict(String value, String zh, String en) {
        SysDictData data = new SysDictData();
        data.setDictType("sys_normal_disable");
        data.setDictValue(value);
        data.setDictLabel(zh);
        data.setDictLabelEn(en);
        return data;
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
        try (InputStream in = I18nContractTest.class.getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
