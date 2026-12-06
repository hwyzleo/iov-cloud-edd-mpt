-- EDD-MPT：积分管理菜单与权限（MKT-POINTS-DSN-CR-001 D-009 / US-009）
-- ============================================================
-- 背景：
--   MKT-POINTS 积分服务已交付管理接口 /api/mpt/points/v1；
--   MPT UI 新增页面 src/views/points/index.vue
--   （单页五页签：账户查询 / 流水查询 / 规则管理 / 人工调整 / 到期清算）。
--   本脚本在「营销管理」目录下新增二级页面「积分管理」，并补齐按钮权限点。
-- 权限点（与后端 @RequiresPermissions 一一对应）：
--   mkt:points:account:query   页面 + 账户列表/详情
--   mkt:points:account:status  账户冻结/解冻
--   mkt:points:ledger:query    流水查询 / 到期清算记录 / 人工调整记录
--   mkt:points:rule:query      规则列表
--   mkt:points:rule:add        规则新建
--   mkt:points:rule:edit       规则修改与启停
--   mkt:points:adjust:grant    人工发放
--   mkt:points:adjust:deduct   人工扣减
--   mkt:points:expire:run      手动触发到期清算
-- 说明：菜单/权限变更后需重新登录或清理登录缓存，否则前端仍按旧权限集合渲染。
--       全部按 path、component、perms 定位，不依赖固定 menu_id；幂等可重跑。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 一级目录：营销管理（沿用既有；不存在时兜底创建）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '营销管理', 0, 25, 'marketing', NULL, NULL, '', 1, 0, 'M', '0', '0', '', 'shopping', 'admin', sysdate()
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = 0 AND path = 'marketing');

SET @marketing_root = (SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'marketing' LIMIT 1);

-- ------------------------------------------------------------
-- 2. 二级页面：积分管理（C 类，组件 points/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '积分管理', @marketing_root, 5, 'points', 'points/index', NULL, '', 1, 0, 'C', '0', '0',
       'mkt:points:account:query', 'star', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @marketing_root AND path = 'points');

SET @points_page = (SELECT menu_id FROM sys_menu
                    WHERE parent_id = @marketing_root AND path = 'points'
                    ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限点（与后端 @RequiresPermissions 一一对应）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '积分账户冻结', @points_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:points:account:status', '#', 'admin', sysdate()
FROM DUAL WHERE @points_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:points:account:status');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '积分流水查询', @points_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:points:ledger:query', '#', 'admin', sysdate()
FROM DUAL WHERE @points_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:points:ledger:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '积分规则查询', @points_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:points:rule:query', '#', 'admin', sysdate()
FROM DUAL WHERE @points_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:points:rule:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '积分规则新建', @points_page, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:points:rule:add', '#', 'admin', sysdate()
FROM DUAL WHERE @points_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:points:rule:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '积分规则修改', @points_page, 5, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:points:rule:edit', '#', 'admin', sysdate()
FROM DUAL WHERE @points_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:points:rule:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '积分人工发放', @points_page, 6, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:points:adjust:grant', '#', 'admin', sysdate()
FROM DUAL WHERE @points_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:points:adjust:grant');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '积分人工扣减', @points_page, 7, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:points:adjust:deduct', '#', 'admin', sysdate()
FROM DUAL WHERE @points_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:points:adjust:deduct');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '积分到期清算', @points_page, 8, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:points:expire:run', '#', 'admin', sysdate()
FROM DUAL WHERE @points_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:points:expire:run');

-- ------------------------------------------------------------
-- 4. 授权
-- 4.1 已拥有营销管理目录的角色自动获得积分管理页面
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @points_page
FROM sys_role_menu rm
WHERE @points_page IS NOT NULL
  AND rm.menu_id = @marketing_root;

-- 4.2 页面可见 → 补齐上级目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
WHERE @points_page IS NOT NULL
  AND rm.menu_id = @points_page;

-- 4.3 超级管理员（1）/超级用户（100）兜底授权页面与按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
CROSS JOIN sys_menu m
WHERE r.role_id IN (1, 100)
  AND (m.menu_id = @points_page
       OR m.menu_id = @marketing_root
       OR m.perms LIKE 'mkt:points:%');

-- 4.4 拥有页面权限的角色获得全部积分按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, m.menu_id
FROM sys_role_menu rm
JOIN sys_menu m ON m.perms LIKE 'mkt:points:%' AND m.menu_type = 'F'
WHERE @points_page IS NOT NULL
  AND rm.menu_id = @points_page;

-- ============================================================
-- 迁移后期望的积分菜单（用于人工核对）
--   目录：营销管理（M，path=marketing）
--   页面：积分管理（C，path=points，component=points/index，perms=mkt:points:account:query）
--   按钮：mkt:points:account:status|ledger:query|rule:query|rule:add|rule:edit|
--         adjust:grant|adjust:deduct|expire:run
--   注意：SGW 需另行配置 /mkt-points/** 路由（本脚本不含网关配置）。
-- ============================================================
