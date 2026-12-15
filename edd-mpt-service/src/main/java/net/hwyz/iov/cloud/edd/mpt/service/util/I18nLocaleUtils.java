package net.hwyz.iov.cloud.edd.mpt.service.util;

import net.hwyz.iov.cloud.edd.mpt.api.domain.SysDictData;
import net.hwyz.iov.cloud.edd.mpt.service.domain.SysMenu;
import org.springframework.beans.BeanUtils;
import org.springframework.context.i18n.LocaleContextHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 门户多语言响应转换工具（EDD-MPT-DSN-CR-003）。
 * <p>
 * 菜单与字典原文始终保留（管理端编辑使用），仅在运行时接口（getRouters/treeselect/
 * /dict/data/type/*）按当前请求语言输出本地化显示名：英文且翻译列非空取英文，否则回退中文。
 * 字典缓存中的对象不做就地修改，返回副本避免污染 Redis 反序列化共享对象。
 * </p>
 *
 * @author hwyz_leo
 */
public final class I18nLocaleUtils {

    public static final String LANG_ZH_CN = "zh-CN";

    public static final String LANG_EN_US = "en-US";

    private I18nLocaleUtils() {
    }

    /**
     * 当前请求是否为英文。
     */
    public static boolean isEnglish() {
        return isEnglish(LocaleContextHolder.getLocale());
    }

    public static boolean isEnglish(Locale locale) {
        return locale != null && "en".equalsIgnoreCase(locale.getLanguage());
    }

    /**
     * 语言标签是否在支持范围内。
     */
    public static boolean isSupportedLang(String lang) {
        return LANG_ZH_CN.equals(lang) || LANG_EN_US.equals(lang);
    }

    /**
     * 按当前语言本地化菜单名（就地更新显示字段，原始中文与 menuNameEn 仍保留）。
     */
    public static void localizeMenuTree(List<SysMenu> menus) {
        if (menus == null || menus.isEmpty()) {
            return;
        }
        for (SysMenu menu : menus) {
            if (isEnglish() && menu.getMenuNameEn() != null && !menu.getMenuNameEn().isBlank()) {
                menu.setMenuName(menu.getMenuNameEn());
            }
            localizeMenuTree(menu.getChildren());
        }
    }

    /**
     * 按当前语言本地化字典标签，返回副本，不修改缓存对象。
     */
    public static List<SysDictData> localizeDictData(List<SysDictData> source) {
        if (source == null) {
            return null;
        }
        List<SysDictData> result = new ArrayList<>(source.size());
        boolean english = isEnglish();
        for (SysDictData item : source) {
            SysDictData copy = new SysDictData();
            BeanUtils.copyProperties(item, copy);
            if (english && item.getDictLabelEn() != null && !item.getDictLabelEn().isBlank()) {
                copy.setDictLabel(item.getDictLabelEn());
            }
            result.add(copy);
        }
        return result;
    }
}
