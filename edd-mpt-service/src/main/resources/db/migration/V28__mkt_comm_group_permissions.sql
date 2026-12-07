-- EDD-MPT：社区群组管理按钮权限（MKT-COMM-DSN-CR-002 §13.6 补充）
-- ============================================================
-- 背景：
--   MKT-COMM 群组子域已交付运营接口 /api/mpt/comm/v1/group；
--   MPT UI「社区管理」页面（沿用 CR-001 的 path=community，component=comm/index）
--   新增「群组管理」页签，本脚本仅补齐按钮权限点，不新增目录/页面。
-- 权限点（与后端 @RequiresPermissions 一一对应）：
--   mkt:comm:group  建群 / 编辑 / 封群 / 解封 / 强制解散
--   mkt:comm:query  群组管理列表 / 群组内容（复用 CR-001 已有查询权限点）
-- 说明：菜单/权限变更后需重新登录或清理登录缓存，否则前端仍按旧权限集合渲染。
--       全部按 path、component、perms 定位，不依赖固定 menu_id；幂等可重跑。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位既有「社区管理」页面（path=community，沿用 CR-001 的 V26）
-- ------------------------------------------------------------
SET @marketing_root = (SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'marketing' LIMIT 1);
SET @comm_page = (SELECT menu_id FROM sys_menu
                  WHERE parent_id = @marketing_root AND path = 'community'
                  ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 2. 按钮权限点：群组管理（menu_type='F'）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '社区群组管理', @comm_page, 7, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:comm:group', '#',
       'admin', sysdate()
FROM DUAL WHERE @comm_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:comm:group');

-- ------------------------------------------------------------
-- 3. 授权
-- 3.1 拥有社区管理页面的角色获得群组按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, m.menu_id
FROM sys_role_menu rm
JOIN sys_menu m ON m.perms = 'mkt:comm:group'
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
       OR m.perms = 'mkt:comm:group');

-- ============================================================
-- 迁移后期望的社区群组菜单（用于人工核对）
--   页面：社区管理（C，path=community，component=comm/index，perms=mkt:comm:query）
--   按钮：mkt:comm:group（群组管理）
--   注意：SGW 需另行配置 /mkt-comm/** 路由（本脚本不含网关配置）。
-- ============================================================
