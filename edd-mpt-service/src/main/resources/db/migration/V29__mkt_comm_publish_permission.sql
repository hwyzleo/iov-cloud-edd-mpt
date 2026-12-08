-- EDD-MPT：社区运营发帖按钮权限（MKT-COMM-DSN-CR-006 §18.9）
-- ============================================================
-- 背景：
--   MKT-COMM 新增运营端发帖/编辑接口 POST|PUT /api/mpt/comm/v1/post；
--   MPT UI「社区管理」页面（沿用 CR-001 的 path=community，component=comm/index）
--   「内容管理」页签新增「发布帖子」「编辑」入口，本脚本仅补齐按钮权限点，不新增目录/页面。
-- 权限点（与后端 @RequiresPermissions 一一对应）：
--   mkt:comm:publish  运营发帖 / 编辑自己发布的帖子
-- 说明：菜单/权限变更后需重新登录或清理登录缓存，否则前端仍按旧权限集合渲染。
--       全部按 path、perms 定位，不依赖固定 menu_id；幂等可重跑。
-- 编号说明：V26（社区页面）/ V27（积分）/ V28（社区群组）已占用，本 CR 递增为 V29。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位既有「社区管理」页面（path=community，沿用 CR-001 的 V26）
-- ------------------------------------------------------------
SET @marketing_root = (SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'marketing' LIMIT 1);
SET @comm_page = (SELECT menu_id FROM sys_menu
                  WHERE parent_id = @marketing_root AND path = 'community'
                  ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 2. 按钮权限点：运营发帖（menu_type='F'）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '社区运营发帖', @comm_page, 8, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:comm:publish', '#',
       'admin', sysdate()
FROM DUAL WHERE @comm_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:comm:publish');

-- ------------------------------------------------------------
-- 3. 授权
-- 3.1 拥有社区管理页面的角色获得发帖按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, m.menu_id
FROM sys_role_menu rm
JOIN sys_menu m ON m.perms = 'mkt:comm:publish'
WHERE @comm_page IS NOT NULL
  AND rm.menu_id = @comm_page;

-- 3.2 页面可见 → 补齐上级目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
WHERE @comm_page IS NOT NULL
  AND rm.menu_id = @comm_page;

-- 3.3 超级管理员（1）/超级用户（100）兜底授权页面、目录与按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
CROSS JOIN sys_menu m
WHERE r.role_id IN (1, 100)
  AND (m.menu_id = @comm_page
       OR m.menu_id = @marketing_root
       OR m.perms = 'mkt:comm:publish');

-- ============================================================
-- 迁移后期望的社区菜单（用于人工核对）
--   页面：社区管理（C，path=community，component=comm/index，perms=mkt:comm:query）
--   按钮：mkt:comm:publish（运营发帖/编辑）
--   注意：SGW 需另行配置 /mkt-comm/** 路由（本脚本不含网关配置）。
-- ============================================================
