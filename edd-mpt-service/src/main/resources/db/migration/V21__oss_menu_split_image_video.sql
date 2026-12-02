-- EDD-OSS：对象存储菜单拆分为「对象存储」目录 + 图片管理 + 视频管理
-- 依据：EDD-OSS-DSN-CR-004 §43（独立视频管理页，与图片列表区分、不合并）
-- ============================================================
-- 变更前：数字底座 → 对象存储管理（edd/oss/image/index，path=ossImage）
-- 变更后：数字底座 → 对象存储（目录，path=oss）
--                        ├─ 图片管理（edd/oss/image/index，path=ossImage）
--                        └─ 视频管理（edd/oss/video/index，path=ossVideo）
-- 幂等：重复执行不会产生重复菜单/权限；已有自定义同名权限不重复插入。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位「数字底座」菜单（按名称定位，回退到服务网关父级，再回退到 2000）
-- ------------------------------------------------------------
SET @base_root = COALESCE(
    (SELECT menu_id FROM sys_menu WHERE menu_name = '数字底座' ORDER BY menu_id LIMIT 1),
    (SELECT parent_id FROM sys_menu WHERE path = 'sgw' ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu WHERE menu_id = 2000)
);

-- ------------------------------------------------------------
-- 2. 新建「对象存储」目录（menu_type=M）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '对象存储', @base_root, 60, 'oss', NULL, NULL, '', 1, 0, 'M', '0', '0', '', 'component', 'admin', sysdate()
FROM DUAL
WHERE @base_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @base_root AND path = 'oss' AND menu_type = 'M');

SET @oss_dir = (SELECT menu_id FROM sys_menu
                WHERE parent_id = @base_root AND path = 'oss' AND menu_type = 'M'
                ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 图片管理：把既有「对象存储管理」页面挂到目录下并改名
-- ------------------------------------------------------------
UPDATE sys_menu
SET parent_id = @oss_dir,
    menu_name = '图片管理',
    order_num = 1,
    visible   = '0',
    status    = '0'
WHERE @oss_dir IS NOT NULL
  AND menu_type = 'C'
  AND (component = 'edd/oss/image/index' OR path = 'ossImage');

-- 补齐图片页按钮权限（CR-002 已实现上传/编辑/替换，但历史迁移未落库）
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '图片上传', m.menu_id, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'oss:image:upload', '#', 'admin', sysdate()
FROM sys_menu m
WHERE m.component = 'edd/oss/image/index'
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:image:upload')
LIMIT 1;

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '图片编辑', m.menu_id, 5, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'oss:image:edit', '#', 'admin', sysdate()
FROM sys_menu m
WHERE m.component = 'edd/oss/image/index'
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:image:edit')
LIMIT 1;

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '图片替换', m.menu_id, 6, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'oss:image:replace', '#', 'admin', sysdate()
FROM sys_menu m
WHERE m.component = 'edd/oss/image/index'
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:image:replace')
LIMIT 1;

-- ------------------------------------------------------------
-- 4. 视频管理：已有同组件页面先归位，再按需新增
-- ------------------------------------------------------------
UPDATE sys_menu
SET parent_id = @oss_dir,
    menu_name = '视频管理',
    order_num = 2,
    visible   = '0',
    status    = '0'
WHERE @oss_dir IS NOT NULL
  AND menu_type = 'C'
  AND component = 'edd/oss/video/index';

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '视频管理', @oss_dir, 2, 'ossVideo', 'edd/oss/video/index', NULL, '', 1, 0, 'C', '0', '0',
       'oss:video:list', 'eye-open', 'admin', sysdate()
FROM DUAL
WHERE @oss_dir IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE component = 'edd/oss/video/index');

SET @oss_video = (SELECT menu_id FROM sys_menu
                  WHERE component = 'edd/oss/video/index' AND parent_id = @oss_dir
                  ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 5. 视频页按钮权限（与 MptVideoController @RequiresPermissions 对齐）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '视频查询', @oss_video, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'oss:video:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @oss_video IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:video:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '视频预览', @oss_video, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'oss:video:preview', '#', 'admin', sysdate()
FROM DUAL
WHERE @oss_video IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:video:preview');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '视频删除', @oss_video, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'oss:video:remove', '#', 'admin', sysdate()
FROM DUAL
WHERE @oss_video IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:video:remove');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '视频上传', @oss_video, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'oss:video:upload', '#', 'admin', sysdate()
FROM DUAL
WHERE @oss_video IS NOT NULL AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'oss:video:upload');

-- 已存在但挂错父级的视频按钮归位到视频管理页
UPDATE sys_menu
SET parent_id = @oss_video
WHERE @oss_video IS NOT NULL
  AND menu_type = 'F'
  AND perms IN ('oss:video:query', 'oss:video:preview', 'oss:video:remove', 'oss:video:upload')
  AND parent_id <> @oss_video;

-- ------------------------------------------------------------
-- 6. 授予超级管理员与超级用户：目录、两个页面及其按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON (m.menu_id = @oss_dir OR m.parent_id = @oss_dir OR m.perms LIKE 'oss:%')
WHERE @oss_dir IS NOT NULL
  AND r.role_id IN (1, 100);
