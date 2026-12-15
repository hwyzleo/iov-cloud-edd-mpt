package net.hwyz.iov.cloud.edd.mpt.service.controller;

import net.hwyz.iov.cloud.framework.audit.annotation.Log;
import net.hwyz.iov.cloud.framework.audit.enums.BusinessType;
import net.hwyz.iov.cloud.framework.common.util.StrUtil;
import net.hwyz.iov.cloud.framework.web.controller.BaseController;
import net.hwyz.iov.cloud.framework.common.bean.AjaxResult;
import net.hwyz.iov.cloud.framework.security.annotation.RequiresPermissions;
import net.hwyz.iov.cloud.framework.security.util.SecurityUtils;
import net.hwyz.iov.cloud.edd.mpt.api.constant.UserConstants;
import net.hwyz.iov.cloud.edd.mpt.service.domain.SysMenu;
import net.hwyz.iov.cloud.edd.mpt.service.service.ISysMenuService;
import net.hwyz.iov.cloud.edd.mpt.service.util.I18nLocaleUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import net.hwyz.iov.cloud.framework.web.i18n.MessageUtils;

/**
 * 菜单信息
 *
 * @author hwyz_leo
 */
@RestController
@RequestMapping("/menu")
public class SysMenuController extends BaseController {
    @Autowired
    private ISysMenuService menuService;

    /**
     * 获取菜单列表
     */
    @RequiresPermissions("system:menu:list")
    @GetMapping("/list")
    public AjaxResult list(SysMenu menu) {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuList(menu, userId);
        return success(menus);
    }

    /**
     * 根据菜单编号获取详细信息
     */
    @RequiresPermissions("system:menu:query")
    @GetMapping(value = "/{menuId}")
    public AjaxResult getInfo(@PathVariable Long menuId) {
        return success(menuService.selectMenuById(menuId));
    }

    /**
     * 获取菜单下拉树列表
     */
    @GetMapping("/treeselect")
    public AjaxResult treeselect(SysMenu menu) {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuList(menu, userId);
        // EDD-MPT-DSN-CR-003：下拉树按当前语言返回菜单名
        I18nLocaleUtils.localizeMenuTree(menus);
        return success(menuService.buildMenuTreeSelect(menus));
    }

    /**
     * 加载对应角色菜单列表树
     */
    @GetMapping(value = "/roleMenuTreeselect/{roleId}")
    public AjaxResult roleMenuTreeselect(@PathVariable("roleId") Long roleId) {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuList(userId);
        I18nLocaleUtils.localizeMenuTree(menus);
        AjaxResult ajax = AjaxResult.success();
        ajax.put("checkedKeys", menuService.selectMenuListByRoleId(roleId));
        ajax.put("menus", menuService.buildMenuTreeSelect(menus));
        return ajax;
    }

    /**
     * 新增菜单
     */
    @RequiresPermissions("system:menu:add")
    @Log(title = "菜单管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysMenu menu) {
        if (!menuService.checkMenuNameUnique(menu)) {
            return error(MessageUtils.resolve("mpt.menu.add.exists", "新增菜单'" + menu.getMenuName() + "'失败，菜单名称已存在", menu.getMenuName()));
        } else if (UserConstants.YES_FRAME.equals(menu.getIsFrame()) && !StrUtil.isHttp(menu.getPath())) {
            return error(MessageUtils.resolve("mpt.menu.add.invalidUrl", "新增菜单'" + menu.getMenuName() + "'失败，地址必须以http(s)://开头", menu.getMenuName()));
        }
        menu.setCreateBy(SecurityUtils.getUsername());
        return toAjax(menuService.insertMenu(menu));
    }

    /**
     * 修改菜单
     */
    @RequiresPermissions("system:menu:edit")
    @Log(title = "菜单管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysMenu menu) {
        if (!menuService.checkMenuNameUnique(menu)) {
            return error(MessageUtils.resolve("mpt.menu.edit.exists", "修改菜单'" + menu.getMenuName() + "'失败，菜单名称已存在", menu.getMenuName()));
        } else if (UserConstants.YES_FRAME.equals(menu.getIsFrame()) && !StrUtil.isHttp(menu.getPath())) {
            return error(MessageUtils.resolve("mpt.menu.edit.invalidUrl", "修改菜单'" + menu.getMenuName() + "'失败，地址必须以http(s)://开头", menu.getMenuName()));
        } else if (menu.getMenuId().equals(menu.getParentId())) {
            return error(MessageUtils.resolve("mpt.menu.edit.parentSelf", "修改菜单'" + menu.getMenuName() + "'失败，上级菜单不能选择自己", menu.getMenuName()));
        }
        menu.setUpdateBy(SecurityUtils.getUsername());
        return toAjax(menuService.updateMenu(menu));
    }

    /**
     * 删除菜单
     */
    @RequiresPermissions("system:menu:remove")
    @Log(title = "菜单管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{menuId}")
    public AjaxResult remove(@PathVariable("menuId") Long menuId) {
        if (menuService.hasChildByMenuId(menuId)) {
            return warn(MessageUtils.resolve("mpt.menu.hasChildren", "存在子菜单,不允许删除"));
        }
        return toAjax(menuService.deleteMenuById(menuId));
    }

    /**
     * 获取路由信息
     *
     * @return 路由信息
     */
    @GetMapping("getRouters")
    public AjaxResult getRouters() {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuTreeByUserId(userId);
        // EDD-MPT-DSN-CR-003：路由菜单名按当前语言返回（英文缺省回退中文）
        I18nLocaleUtils.localizeMenuTree(menus);
        return success(menuService.buildMenus(menus));
    }
}