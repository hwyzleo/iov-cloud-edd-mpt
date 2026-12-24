-- ============================================================
-- EDD-MPT：CRM 预约试驾管理菜单与权限（MKT-CRM-DSN-CR-001 §8）
-- ============================================================
-- 背景：
--   MKT-CRM 已交付预约试驾管理接口 /api/mpt/crm/v1/test-drive；
--   MPT UI 新增 3 个页面：
--     src/views/crm/appointment/index.vue（预约单列表 + 确认/完成/爽约/取消）
--     src/views/crm/vehicle/index.vue（试驾车资源 CRUD）
--     src/views/crm/slot/index.vue（试驾时段配额 CRUD）
--   本脚本新增一级目录「CRM」及其下 3 个二级页面，并补齐操作权限点。
-- 权限点（与后端 @RequiresPermissions 一一对应）：
--   mkt:crm:query   3 个页面 + 预约/试驾车/时段配额查询接口
--   mkt:crm:manage  预约确认/完成/爽约/取消 + 试驾车资源/时段配额新增/修改/删除
-- 最终菜单层级：CRM / 预约试驾（appointment）、试驾车资源（vehicle）、时段配额（slot）。
-- 说明：全部按 path、component、perms 定位，不依赖固定 menu_id；幂等可重跑。
--       菜单/权限变更后需重新登录或清理登录缓存，前端才按新菜单树渲染。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 一级目录：CRM（M 类）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT 'CRM', 'CRM', 0, 26, 'crm', NULL, NULL, '', 1, 0, 'M', '0', '0', '', 'customer', 'admin', sysdate()
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = 0 AND path = 'crm');

SET @crm_root = (SELECT menu_id FROM sys_menu
                 WHERE parent_id = 0 AND path = 'crm'
                 ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 2. 二级页面（C 类）
-- ------------------------------------------------------------
-- 2.1 预约试驾（预约单列表）
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '预约试驾', 'Test Drive Appointments', @crm_root, 1, 'appointment', 'crm/appointment/index', NULL, '',
       1, 0, 'C', '0', '0', 'mkt:crm:query', 'list', 'admin', sysdate()
FROM DUAL
WHERE @crm_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @crm_root AND path = 'appointment');

SET @appointment_page = (SELECT menu_id FROM sys_menu
                         WHERE parent_id = @crm_root AND path = 'appointment'
                         ORDER BY menu_id LIMIT 1);

-- 2.2 试驾车资源
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '试驾车资源', 'Test Drive Vehicles', @crm_root, 2, 'vehicle', 'crm/vehicle/index', NULL, '',
       1, 0, 'C', '0', '0', 'mkt:crm:query', 'vehicle', 'admin', sysdate()
FROM DUAL
WHERE @crm_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @crm_root AND path = 'vehicle');

SET @vehicle_page = (SELECT menu_id FROM sys_menu
                     WHERE parent_id = @crm_root AND path = 'vehicle'
                     ORDER BY menu_id LIMIT 1);

-- 2.3 时段配额
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '时段配额', 'Test Drive Slots', @crm_root, 3, 'slot', 'crm/slot/index', NULL, '',
       1, 0, 'C', '0', '0', 'mkt:crm:query', 'time-range', 'admin', sysdate()
FROM DUAL
WHERE @crm_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @crm_root AND path = 'slot');

SET @slot_page = (SELECT menu_id FROM sys_menu
                  WHERE parent_id = @crm_root AND path = 'slot'
                  ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限（F 类，父级=预约试驾页面；查询权限由页面承载）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '预约试驾管理', 'Test Drive Management', @appointment_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mkt:crm:manage', '#', 'admin', sysdate()
FROM DUAL
WHERE @appointment_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:crm:manage');

SET @crm_manage_btn = (SELECT menu_id FROM sys_menu
                       WHERE perms = 'mkt:crm:manage' AND menu_type = 'F'
                       ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 4. 授权
-- 4.1 已拥有 CRM 目录的角色获得 3 个页面
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, p.menu_id
FROM sys_role_menu rm
INNER JOIN sys_menu p ON p.menu_id IN (@appointment_page, @vehicle_page, @slot_page)
WHERE @crm_root IS NOT NULL
  AND rm.menu_id = @crm_root;

-- 4.2 拥有任一 CRM 页面的角色自动获得 CRM 目录与操作按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @crm_root
FROM sys_role_menu rm
WHERE @crm_root IS NOT NULL
  AND rm.menu_id IN (@appointment_page, @vehicle_page, @slot_page);

INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @crm_manage_btn
FROM sys_role_menu rm
WHERE @crm_manage_btn IS NOT NULL
  AND rm.menu_id IN (@appointment_page, @vehicle_page, @slot_page);

-- 4.3 超级管理员（1）/超级用户（100）兜底授权 CRM 目录、页面与按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
  ON m.menu_id IN (@crm_root, @appointment_page, @vehicle_page, @slot_page, @crm_manage_btn)
  OR m.perms LIKE 'mkt:crm:%'
WHERE r.role_id IN (1, 100)
  AND m.menu_id IS NOT NULL;

-- ============================================================
-- 迁移后期望的 CRM 菜单（用于人工核对）
--   目录：CRM（M，path=crm，icon=customer）
--   页面：预约试驾（C，path=appointment，component=crm/appointment/index，perms=mkt:crm:query）
--         试驾车资源（C，path=vehicle，component=crm/vehicle/index，perms=mkt:crm:query）
--         时段配额（C，path=slot，component=crm/slot/index，perms=mkt:crm:query）
--   按钮：预约试驾管理（F，perms=mkt:crm:manage，父级=预约试驾页面）
--   路由：/crm/appointment、/crm/vehicle、/crm/slot
--   注意：MPT 网关需按 /mkt-crm/** 路由到 mkt-crm 服务（本脚本不含网关配置）。
-- ============================================================
