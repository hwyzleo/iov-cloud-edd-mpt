-- EDD-OSS：对象存储新增「私有资源包」管理页面与权限（EDD-OSS-DSN-CR-005 §8.2）
-- ============================================================
-- 背景：
--   OSS 已交付 MPT 私有资源包管理接口 /api/mpt/private-package/v1/objects
--   （list/query/download-url/remove），MPT UI 新增页面
--   src/views/edd/oss/privatePackage/index.vue。
--   本脚本在「数字底座 → 对象存储」目录下新增「私有资源包」页面，并补齐按钮权限点。
-- 权限点：oss:private-package:list / query / download / remove
-- 幂等：重复执行不会产生重复菜单/权限；已有自定义同名权限不重复插入。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位「对象存储」目录（优先 V21 已建目录，回退到数字底座父级，再回退到 2000）
-- ------------------------------------------------------------
SET @base_root = COALESCE(
    (SELECT menu_id FROM sys_menu WHERE menu_name = '数字底座' ORDER BY menu_id LIMIT 1),
    (SELECT parent_id FROM sys_menu WHERE path = 'sgw' ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu WHERE menu_id = 2000)
);

SET @oss_dir = COALESCE(
    (SELECT menu_id FROM sys_menu WHERE parent_id = @base_root AND path = 'oss' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT parent_id FROM sys_menu WHERE component = 'edd/oss/image/index' ORDER BY menu_id LIMIT 1),
    @base_root
);

-- ------------------------------------------------------------
-- 2. 私有资源包页面（组件 edd/oss/privatePackage/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '私有资源包', @oss_dir, 3, 'ossPrivatePackage', 'edd/oss/privatePackage/index', NULL, '', 1, 0, 'C',
       '0', '0', 'oss:private-package:list', 'lock', 'admin', sysdate()
FROM DUAL
WHERE @oss_dir IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE component = 'edd/oss/privatePackage/index');

SET @oss_private_package = (SELECT menu_id FROM sys_menu
                            WHERE component = 'edd/oss/privatePackage/index'
                            ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限（与 MptPrivatePackageController @RequiresPermissions 对齐）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '私有包查询', @oss_private_package, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'oss:private-package:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @oss_private_package IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:private-package:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '私有包下载', @oss_private_package, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'oss:private-package:download', '#', 'admin', sysdate()
FROM DUAL
WHERE @oss_private_package IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:private-package:download');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '私有包删除', @oss_private_package, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'oss:private-package:remove', '#', 'admin', sysdate()
FROM DUAL
WHERE @oss_private_package IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:private-package:remove');

-- 已存在但挂错父级的私有包按钮归位
UPDATE sys_menu
SET parent_id = @oss_private_package
WHERE @oss_private_package IS NOT NULL
  AND menu_type = 'F'
  AND perms IN ('oss:private-package:query', 'oss:private-package:download', 'oss:private-package:remove')
  AND parent_id <> @oss_private_package;

-- ------------------------------------------------------------
-- 4. 授予超级管理员与超级用户：页面及其按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON (m.menu_id = @oss_private_package OR m.parent_id = @oss_private_package)
WHERE @oss_private_package IS NOT NULL
  AND r.role_id IN (1, 100);
