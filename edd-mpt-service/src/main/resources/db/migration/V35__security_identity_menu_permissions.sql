-- ============================================================
-- EDD-MPT：「安全 → 身份目录」菜单与权限点（SEC-EIAM-DSN-CR-002 §13.7 TODO 落地）
-- ============================================================
-- 背景：
--   身份目录管理页（src/views/security/identity/index.vue）此前以 MPT-UI 静态路由
--   （constantRoutes /security/identity）挂载，未登记菜单权限中心、未加 v-hasPermi；
--   EIAM 管理 API（/prod-api/auth/identity/**）暂复用 system:user:list|edit 权限点。
-- 本脚本：
--   1) 新增一级目录「安全」(M, path=security, icon=lock)；
--   2) 其下新增页面「身份目录」(C, path=identity, component=security/identity/index,
--      perms=security:identity:list, icon=peoples)；
--   3) 新增 4 个按钮权限（F，父级=身份目录）：
--      security:identity:resetPassword / enable / disable / unlock；
--   4) 授权：admin(1) / common(2) / SuperUser(100) 兜底（1、2 与迁移前实际可用人群一致：
--      common 已拥有 system:user:list|edit）；其他角色由权限管理员显式授予；
--   5) 补齐上级目录授权（页面/按钮可见时必有「安全」目录）。
-- 说明：
--   1) 全部按 path、perms 定位，不依赖固定 menu_id；幂等可重跑。
--   2) 含 menu_name_en（EDD-MPT-DSN-CR-003 多语言），前端按语言回退中文。
--   3) EIAM 侧 @RequiresPermissions 同步切换为 security:identity:* 专用权限点，
--      需与 edd-mpt（本脚本）同步发布后生效。
--   4) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- 最终菜单层级：安全 / 身份目录，路由 /security/identity。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 一级目录：安全（M 类）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '安全', 'Security', 0, 90, 'security', NULL, NULL, '', 1, 0, 'M', '0', '0', '', 'lock', 'admin', sysdate()
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = 0 AND path = 'security');

SET @security_root = (SELECT menu_id FROM sys_menu
                      WHERE parent_id = 0 AND path = 'security'
                      ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 2. 页面：身份目录（C 类）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '身份目录', 'Identity Directory', @security_root, 1, 'identity', 'security/identity/index', NULL, '',
       1, 0, 'C', '0', '0', 'security:identity:list', 'peoples', 'admin', sysdate()
FROM DUAL
WHERE @security_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @security_root AND path = 'identity');

SET @identity_page = (SELECT menu_id FROM sys_menu
                      WHERE parent_id = @security_root AND path = 'identity'
                      ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限（F 类，父级=身份目录；查询权限由页面承载）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '重置密码', 'Reset Password', @identity_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'security:identity:resetPassword', '#', 'admin', sysdate()
FROM DUAL
WHERE @identity_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'security:identity:resetPassword');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '启用账号', 'Enable Account', @identity_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'security:identity:enable', '#', 'admin', sysdate()
FROM DUAL
WHERE @identity_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'security:identity:enable');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '停用账号', 'Disable Account', @identity_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'security:identity:disable', '#', 'admin', sysdate()
FROM DUAL
WHERE @identity_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'security:identity:disable');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '解锁账号', 'Unlock Account', @identity_page, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'security:identity:unlock', '#', 'admin', sysdate()
FROM DUAL
WHERE @identity_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'security:identity:unlock');

-- ------------------------------------------------------------
-- 4. 授权
-- 4.1 兜底角色（admin=1 / common=2 / SuperUser=100）获得目录、页面与全部按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.menu_id IN (@security_root, @identity_page)
        OR m.perms LIKE 'security:identity:%'
WHERE r.role_id IN (1, 2, 100)
  AND @identity_page IS NOT NULL;

-- 4.2 已有身份目录页面或任一 security:identity:* 按钮的角色，补齐上级目录
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @security_root
FROM sys_role_menu rm
WHERE @security_root IS NOT NULL
  AND rm.menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'security:identity:%')
  AND NOT EXISTS (SELECT 1 FROM sys_role_menu x
                  WHERE x.role_id = rm.role_id AND x.menu_id = @security_root);

-- 4.3 已有任一 security:identity:* 按钮的角色，补齐身份目录页面（按钮必须挂在可见页面下）
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @identity_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @identity_page IS NOT NULL
  AND m.perms LIKE 'security:identity:%'
  AND m.menu_id <> @identity_page;

-- ============================================================
-- 迁移后期望的安全域菜单（用于人工核对）
--   一级目录：安全（M，path=security，icon=lock，order_num=90）
--   页面：身份目录（C，path=identity，component=security/identity/index，
--         perms=security:identity:list，icon=peoples）
--   按钮：security:identity:resetPassword / enable / disable / unlock（F，父级=身份目录）
--   路由：/security/identity
--   授权：role_id 1 / 2 / 100 → 目录 + 页面 + 4 按钮（共 6 个节点）
-- ============================================================
