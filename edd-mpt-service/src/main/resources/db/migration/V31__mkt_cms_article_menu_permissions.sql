-- ============================================================
-- EDD-MPT：「营销管理 / 内容管理」下新增「文章管理」页面（MKT-CMS-DSN-CR-011 / D-030）
-- ============================================================
-- 背景：
--   「营销管理 / 内容管理」已在 V15 改造为目录，含「协议管理」页面，V30 追加「活动管理」；
--   本脚本在同目录下新增「文章管理」，把文章从「App运营 → 探索页管理 → 文章」页签迁出。
-- 本脚本：
--   1) 在「内容管理」目录下新增 C 类页面「文章管理」
--      （path=article，component=cms/article/index，perms=mkt:cms:explore:query）；
--   2) 新增 5 个按钮权限（沿用探索页权限码，不新增 mkt:cms:article:*）：
--      mkt:cms:explore:query / add / edit / publish / offline；
--   3) 已拥有「内容管理」页面或探索页权限的角色自动获得「文章管理」页面与按钮；
--   4) 超级管理员（1）/超级用户（100）兜底。
-- 最终菜单层级：营销管理 / 内容管理 / 文章管理，路由 /marketing/content/article。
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
-- 2. 新增三级页面：文章管理（C 类）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '文章管理', @content_menu, 3, 'article', 'cms/article/index', NULL, '', 1, 0, 'C', '0', '0',
       'mkt:cms:explore:query', 'documentation', 'admin', sysdate()
FROM DUAL
WHERE @content_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @content_menu AND path = 'article');

SET @article_page = (SELECT menu_id FROM sys_menu
                     WHERE parent_id = @content_menu AND path = 'article'
                     ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限（F 类，父级=文章管理页面；沿用探索页权限码）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '文章查询', @article_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:explore:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @article_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @article_page
                    AND menu_type = 'F' AND perms = 'mkt:cms:explore:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '文章新增', @article_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:explore:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @article_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @article_page
                    AND menu_type = 'F' AND perms = 'mkt:cms:explore:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '文章修改', @article_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:explore:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @article_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @article_page
                    AND menu_type = 'F' AND perms = 'mkt:cms:explore:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '文章发布', @article_page, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:explore:publish', '#', 'admin', sysdate()
FROM DUAL
WHERE @article_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @article_page
                    AND menu_type = 'F' AND perms = 'mkt:cms:explore:publish');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '文章下线', @article_page, 5, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:cms:explore:offline', '#', 'admin', sysdate()
FROM DUAL
WHERE @article_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @article_page
                    AND menu_type = 'F' AND perms = 'mkt:cms:explore:offline');

-- ------------------------------------------------------------
-- 4. 授权
-- 4.1 已拥有「内容管理」页面或探索页权限的角色，自动获得「文章管理」页面
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @article_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @article_page IS NOT NULL
  AND (m.menu_id = @content_menu OR m.perms LIKE 'mkt:cms:explore:%');

-- 4.2 已拥有「内容管理」或「文章管理」页面的角色，自动获得文章域全部按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, child.menu_id
FROM sys_role_menu rm
INNER JOIN sys_menu child ON child.parent_id = @article_page
WHERE @article_page IS NOT NULL
  AND child.menu_type = 'F'
  AND rm.menu_id IN (@content_menu, @article_page);

-- 4.3 文章管理页面可见 → 补齐上级目录（内容管理、营销管理）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @content_menu
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @content_menu IS NOT NULL
  AND (m.menu_id = @article_page OR m.perms LIKE 'mkt:cms:explore:%');

INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @marketing_root IS NOT NULL
  AND (m.menu_id IN (@content_menu, @article_page) OR m.perms LIKE 'mkt:cms:explore:%');

-- 4.4 超级管理员（1）与超级用户（100）兜底授权文章域全部菜单
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
  ON m.menu_id = @article_page OR m.parent_id = @article_page OR m.menu_id IN (@content_menu, @marketing_root)
WHERE r.role_id IN (1, 100)
  AND m.menu_id IS NOT NULL;
