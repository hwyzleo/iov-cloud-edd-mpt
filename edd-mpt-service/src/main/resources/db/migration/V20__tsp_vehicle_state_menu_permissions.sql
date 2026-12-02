-- EDD-MPT：车联「车辆状态 → 状态快照」菜单与权限（IOV-TSP-DSN-CR-026 §3 / §12.6）
-- ============================================================
-- 背景：
--   IOV-TSP 已交付 MPT 车辆状态快照接口：
--     GET    /api/mpt/vehicle-state/v1/vehicles/{vin}/snapshot                     （tsp:vehicle:status:query）
--     PATCH  /api/mpt/vehicle-state/v1/vehicles/{vin}/snapshot/test-overrides       （tsp:vehicle:status:edit）
--     DELETE /api/mpt/vehicle-state/v1/vehicles/{vin}/snapshot/test-overrides       （tsp:vehicle:status:edit）
--   MPT UI 新增「车辆状态 → 状态快照」页面，业务请求直连 IOV-TSP。
--   页面归属「车联管理」（整车动态状态域），**不放在终端管理/TBOX 管理下**：
--   快照描述整车而非 TBOX，更换终端不改变快照的车辆业务身份。
-- 说明：
--   1) 全部按 path、perms 定位，不依赖固定 menu_id；幂等可重跑。
--   2) 角色 1/100 兜底授予目录、页面与按钮；其他角色由权限管理员显式授权。
--   3) 页面授权必须能补齐上级目录。
--   4) query 与 edit 是**两个独立权限点**：仅有 query 的角色不得编辑/清除测试覆盖。
--   5) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位「车联管理」目录（按 path=iov 且顶层定位，回退到菜单名、再回退 2226）
-- ------------------------------------------------------------
SET @iov_root = COALESCE(
    (SELECT menu_id FROM sys_menu WHERE path = 'iov' AND parent_id = 0 ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu WHERE menu_name = '车联管理' AND menu_type = 'M' ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu WHERE menu_id = 2226)
);

-- ------------------------------------------------------------
-- 2. 目录：车辆状态（M，path=vehicle-state）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '车辆状态', @iov_root, 15, 'vehicle-state', NULL, NULL, '', 1, 0, 'M', '0', '0', '', 'chart',
       'admin', sysdate()
FROM DUAL
WHERE @iov_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @iov_root AND path = 'vehicle-state');

SET @state_root = (SELECT menu_id FROM sys_menu WHERE parent_id = @iov_root AND path = 'vehicle-state'
                   ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 页面：状态快照（C，component=iov/tsp/vehicleState/index，perms=tsp:vehicle:status:query）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '状态快照', @state_root, 1, 'snapshot', 'iov/tsp/vehicleState/index', NULL, '', 1, 0, 'C', '0', '0',
       'tsp:vehicle:status:query', 'monitor', 'admin', sysdate()
FROM DUAL
WHERE @state_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @state_root AND path = 'snapshot');

SET @snapshot_page = (SELECT menu_id FROM sys_menu WHERE parent_id = @state_root AND path = 'snapshot'
                      ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 4. 按钮权限点：测试覆盖编辑/清除（F，perms=tsp:vehicle:status:edit）
--    与后端 @RequiresPermissions 一一对应；query 权限不被隐式扩大
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '测试覆盖编辑', @snapshot_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'tsp:vehicle:status:edit',
       '#', 'admin', sysdate()
FROM DUAL WHERE @snapshot_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tsp:vehicle:status:edit');

-- ------------------------------------------------------------
-- 5. 授权
-- 5.1 超级管理员（1）/超级用户（100）兜底授予目录、页面与按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
CROSS JOIN sys_menu m
WHERE r.role_id IN (1, 100)
  AND (m.menu_id IN (@state_root, @snapshot_page)
       OR m.perms IN ('tsp:vehicle:status:query', 'tsp:vehicle:status:edit'));

-- ------------------------------------------------------------
-- 5.2 已拥有车辆状态页面/权限点的角色补齐上级目录（页面授权必须能补齐上级目录）
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @state_root
FROM sys_role_menu rm
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @state_root IS NOT NULL
  AND (m.menu_id = @snapshot_page
       OR m.perms IN ('tsp:vehicle:status:query', 'tsp:vehicle:status:edit'));

-- ============================================================
-- 迁移后期望的车辆状态菜单（用于人工核对）
--   车联管理（M，path=iov）
--     / 车辆状态（M，path=vehicle-state）
--       / 状态快照（C，path=snapshot，component=iov/tsp/vehicleState/index，tsp:vehicle:status:query）
--         / 测试覆盖编辑（F，tsp:vehicle:status:edit）
-- ============================================================
