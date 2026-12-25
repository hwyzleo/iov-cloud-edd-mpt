-- ============================================================
-- EDD-MPT：「营销管理 / 内容管理」下新增「服务页管理」菜单与按钮权限
-- （EDD-MPT-REQ-CR-005 / EDD-MPT-DSN-CR-005）
-- ============================================================
-- 背景：
--   服务页管理与协议管理、活动管理、文章管理同属内容管理域；服务页接口由
--   MKT-CMS 属主服务提供，本仓库负责在菜单权限中心登记页面与操作权限点。
-- 本脚本：
--   1) 沿用「营销管理（path=marketing）→ 内容管理（path=content）」目录树，
--      在内容管理下新增 C 类页面「服务页管理」
--      （path=service，component=cms/service/index，perms=mkt:cms:service:query）；
--   2) 新增 4 个 F 类按钮权限（父级=服务页管理页面）：
--      mkt:cms:service:add / edit / publish / offline；
--      查询权限由页面 C 承载，不新增其他权限码；
--   3) 已拥有「内容管理」目录或探索页权限（mkt:cms:explore:%）的角色自动获得服务页页面；
--   4) 拥有「内容管理」或「服务页管理」页面的角色自动获得服务页全部 4 个按钮；
--   5) 服务页可见时补齐上级目录（内容管理、营销管理）；
--   6) 超级管理员（1）与超级用户（100）兜底授权服务域全部菜单（含上级目录）。
-- 说明：
--   1) 全部按 path、perms 定位，不依赖固定 menu_id；幂等可重跑。
--   2) 含 menu_name_en（EDD-MPT-DSN-CR-003 多语言），前端按语言回退中文。
--   3) 不修改既有权限码，不改变/不回收既有角色对 explore 等其他模块的授权。
--   4) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- 最终菜单层级：营销管理 / 内容管理 / 服务页管理，路由 /marketing/content/service。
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
-- 2. 新增三级页面：服务页管理（C 类）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务页管理', 'Service Page Management', @content_menu, 4, 'service', 'cms/service/index', NULL, '',
       1, 0, 'C', '0', '0', 'mkt:cms:service:query', 'guide', 'admin', sysdate()
FROM DUAL
WHERE @content_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @content_menu AND path = 'service');

SET @service_page = (SELECT menu_id FROM sys_menu
                     WHERE parent_id = @content_menu AND path = 'service'
                     ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限（F 类，父级=服务页管理页面；查询权限由页面承载）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务页新增', 'Service Page Add', @service_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:cms:service:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @service_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:service:add');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务页修改', 'Service Page Edit', @service_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:cms:service:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @service_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:service:edit');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务页发布', 'Service Page Publish', @service_page, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:cms:service:publish', '#', 'admin', sysdate()
FROM DUAL
WHERE @service_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:service:publish');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务页下线', 'Service Page Offline', @service_page, 5, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:cms:service:offline', '#', 'admin', sysdate()
FROM DUAL
WHERE @service_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:service:offline');

-- ------------------------------------------------------------
-- 4. 授权
-- 4.1 已拥有「内容管理」目录或探索页权限的角色，自动获得「服务页管理」页面
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @service_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @service_page IS NOT NULL
  AND (m.menu_id = @content_menu OR m.perms LIKE 'mkt:cms:explore:%');

-- 4.2 拥有「内容管理」或「服务页管理」页面的角色，自动获得服务页全部按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, child.menu_id
FROM sys_role_menu rm
INNER JOIN sys_menu child ON child.parent_id = @service_page
WHERE @service_page IS NOT NULL
  AND child.menu_type = 'F'
  AND rm.menu_id IN (@content_menu, @service_page);

-- 4.3 服务页可见 → 补齐上级目录（内容管理、营销管理）
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @content_menu
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @content_menu IS NOT NULL
  AND (m.menu_id = @service_page OR m.perms LIKE 'mkt:cms:service:%');

INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @marketing_root IS NOT NULL
  AND (m.menu_id IN (@content_menu, @service_page) OR m.perms LIKE 'mkt:cms:service:%');

-- 4.4 超级管理员（1）与超级用户（100）兜底授权服务域全部菜单（页面+按钮+上级目录）
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.menu_id IN (@service_page, @content_menu, @marketing_root)
        OR m.perms LIKE 'mkt:cms:service:%'
WHERE r.role_id IN (1, 100)
  AND m.menu_id IS NOT NULL;

-- ============================================================
-- 迁移后期望的服务域菜单（用于人工核对）
--   一级目录：营销管理（M，path=marketing）
--   二级目录：内容管理（M，path=content，component=NULL）
--   三级页面：服务页管理（C，path=service，component=cms/service/index，perms=mkt:cms:service:query）
--   按钮：mkt:cms:service:add|edit|publish|offline（F，父级=服务页管理，order_num=2..5）
--   路由：/marketing/content/service
-- ============================================================
