-- ============================================================
-- EDD-MPT：内容管理下新增「活动管理」页面（MKT-CMS-DSN-CR-008 / D-025）
-- ============================================================
-- 背景：
--   「营销管理 / 内容管理」已在 V15 改造为目录，含「协议管理」页面；
--   本脚本在其下新增同级页面「活动管理」，承载活动内容维护、发布与下线。
-- 本脚本：
--   1) 在「内容管理」目录下新增 C 类页面「活动管理」
--      （path=activity，component=cms/activity/index，perms=mkt:cms:activity:query）；
--   2) 新增 5 个按钮权限：mkt:cms:activity:query / add / edit / publish / offline；
--   3) 已拥有「内容管理」页面或协议权限的角色自动获得「活动管理」页面；
--   4) 超级管理员（1）/超级用户（100）兜底。
-- 最终菜单层级：营销管理 / 内容管理 / 活动管理，路由 /marketing/content/activity。
-- 全部按 path、perms 定位，不依赖固定 menu_id；幂等可重跑。
-- 说明：菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位：营销管理目录 → 内容管理目录
-- ------------------------------------------------------------
SET @marketing_root = (SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'marketing' LIMIT 1);

SET @content_menu = (SELECT menu_id FROM sys_menu
                     WHERE menu_name = '内容管理' AND path = 'content'
                       AND (@marketing_root IS NULL OR parent_id = @marketing_root)
                     ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 2. 新增三级页面：活动管理（C 类）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '活动管理', @content_menu, 2, 'activity', 'cms/activity/index', NULL, '', 1, 0, 'C', '0', '0',
       'mkt:cms:activity:query', 'date', 'admin', sysdate()
FROM DUAL
WHERE @content_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @content_menu AND path = 'activity');

SET @activity_page = (SELECT menu_id FROM sys_menu
                      WHERE parent_id = @content_menu AND path = 'activity'
                      ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限（F 类，父级=活动管理页面）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '活动查询', @activity_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:activity:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @activity_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @activity_page
                    AND menu_type = 'F' AND perms = 'mkt:cms:activity:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '活动新增', @activity_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:activity:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @activity_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:activity:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '活动修改', @activity_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:activity:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @activity_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:activity:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '活动发布', @activity_page, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:activity:publish', '#', 'admin', sysdate()
FROM DUAL
WHERE @activity_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:activity:publish');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '活动下线', @activity_page, 5, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:activity:offline', '#', 'admin', sysdate()
FROM DUAL
WHERE @activity_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:activity:offline');

-- ------------------------------------------------------------
-- 4. 授权
-- 4.1 已拥有「内容管理」页面或协议权限的角色，自动获得「活动管理」页面
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @activity_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @activity_page IS NOT NULL
  AND (m.menu_id = @content_menu OR m.perms LIKE 'mkt:cms:agreement:%');

-- 4.2 已拥有「内容管理」页面或「活动管理」页面的角色，自动获得活动域全部按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, child.menu_id
FROM sys_role_menu rm
INNER JOIN sys_menu child ON child.parent_id = @activity_page
WHERE @activity_page IS NOT NULL
  AND child.menu_type = 'F'
  AND rm.menu_id IN (@content_menu, @activity_page);

-- 4.3 活动管理页面可见 → 补齐上级目录（内容管理、营销管理）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @content_menu
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @content_menu IS NOT NULL
  AND (m.menu_id = @activity_page OR m.perms LIKE 'mkt:cms:activity:%');

INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @marketing_root IS NOT NULL
  AND (m.menu_id IN (@content_menu, @activity_page) OR m.perms LIKE 'mkt:cms:activity:%');

-- 4.4 超级管理员（1）与超级用户（100）兜底授权活动域全部菜单
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.perms LIKE 'mkt:cms:activity:%'
        OR m.menu_id IN (@content_menu, @marketing_root)
WHERE r.role_id IN (1, 100);

-- ============================================================
-- 迁移后期望的活动域菜单（用于人工核对）
--   一级目录：营销管理（M，path=marketing）
--   二级目录：内容管理（M，path=content，component=NULL）
--   三级页面：活动管理（C，path=activity，component=cms/activity/index，perms=mkt:cms:activity:query）
--   按钮：mkt:cms:activity:add|edit|publish|offline（F，父级=活动管理；查询权限由页面承载）
--   路由：/marketing/content/activity
-- ============================================================
