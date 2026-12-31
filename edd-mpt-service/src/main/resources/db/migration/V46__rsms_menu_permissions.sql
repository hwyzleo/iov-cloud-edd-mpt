-- ============================================================
-- EDD-MPT：车联管理 → 国地标监管管理入口 菜单与权限（Flyway V46）
-- （EDD-MPT-REQ/DSN-CR-014，VFR-12-004，GB/T 32960 监管）
-- ============================================================
-- 背景：
--   IOV-RSMS 提供国地标（GB/T 32960）监管后台管理 API；EDD-MPT-UI 随
--   IOV-RSMS-DSN-CR-001 落地六类页面（src/views/iov/rsms/*）。
--   本脚本登记目录、六类页面与按钮权限点，三端一致：
--     sys_menu.perms = IOV-RSMS @RequiresPermissions = MPT-UI v-hasPermi
-- 本脚本：
--   1) 定位「车联管理」目录（M，path=iov，顶层）；
--   2) 定位 / 防御性补建「国地标」目录（M，path=rsms，父级=车联管理）；
--   3) 定位 / 创建六类页面（C，父级=国地标，order_num=1~6）：
--      服务端平台 path=serverPlatform、客户端平台 path=clientPlatform、
--      上报车辆 path=vehicle、国标消息历史 path=message、
--      国标报警历史 path=alarm、国标检测报告 path=report；
--   4) 定位 / 创建 25 个按钮权限（F，父级=各自页面，order_num=1~n）：
--      服务端平台 query/add/edit/delete/test（5）
--      客户端平台 query/add/edit/delete/test（5）
--      上报车辆 query/add/edit/export（4）
--      国标消息历史 query/resend/export（3）
--      国标报警历史 query/handle/export（3）
--      国标检测报告 query/add/edit/delete/export（5）
--   5) 仅对 menu_name_en 为空的目录/页面/按钮节点回填英文名；
--   6) 角色 1（admin）/100（SuperUser）兜底授予存在的目录 + 六页面 + 25 按钮
--      及完整上级链路（车联管理 / 国地标）；已拥有目标页面或按钮的角色补齐
--      所见父级链路；不向 common(2) 或其他无关角色自动扩散授权。
-- 说明：
--   1) 全部按父级+path/perms 定位，不硬编码 menu_id；缺失才创建，
--      已存在节点保留原 menu_id、名称、组件、路径、perms 与顺序。
--   2) 纯 DML、无 DDL；不修改历史脚本（含 V1~V45）；幂等可重跑，
--      重复执行无重复节点/授权，不覆盖既有修改。
--   3) Fail-safe：车联管理缺失时跳过下级创建与授权，仅对已存在节点做
--      空值英文回填；不产生孤儿菜单；不回收既有授权；不扩权 common(2)。
--   4) 既有生产「国地标」页面若使用历史 path/perms（如 reportVehicle 等），
--      按“已存在保留原字段”原则不改写，本脚本仅登记并授权共享契约新路径/权限点。
--   5) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- 节点统计（空基线）：1 目录 + 6 页面 + 25 按钮 = 32 节点；
--   权限码恰为 31 条：6 条页面 list + 25 条按钮权限（iov:rsms:<resource>:<action>）。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位「车联管理」目录（M，path=iov，顶层；不硬编码 menu_id）
-- ------------------------------------------------------------
SET @iov_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND path = 'iov' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND menu_name = '车联管理' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 2. 定位 / 创建目录：国地标（M，path=rsms，父级=车联管理）
-- ------------------------------------------------------------
SET @rsms_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND path = 'rsms' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND menu_name = '国地标' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);
SET @rsms_order = (SELECT COALESCE(MAX(order_num), 0) + 1 FROM sys_menu WHERE parent_id = @iov_root);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国地标', 'National & Local Standards', @iov_root, @rsms_order, 'rsms', NULL, NULL, '',
       1, 0, 'M', '0', '0', '', 'globe', 'admin', sysdate()
FROM DUAL
WHERE @iov_root IS NOT NULL
  AND @rsms_root IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @iov_root AND path = 'rsms' AND menu_type = 'M');
SET @rsms_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND path = 'rsms' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND menu_name = '国地标' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 3.1 定位 / 创建页面：服务端平台（C，父级=国地标，order_num=1）
-- ------------------------------------------------------------
SET @sp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'serverPlatform' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:serverPlatform:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务端平台', 'Server Platform', @rsms_root, 1, 'serverPlatform', 'iov/rsms/serverPlatform/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:rsms:serverPlatform:list', 'server', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @sp_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND path = 'serverPlatform' AND menu_type = 'C');
SET @sp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'serverPlatform' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:serverPlatform:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 3.2 定位 / 创建页面：客户端平台（C，父级=国地标，order_num=2）
-- ------------------------------------------------------------
SET @cp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'clientPlatform' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:clientPlatform:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '客户端平台', 'Client Platform', @rsms_root, 2, 'clientPlatform', 'iov/rsms/clientPlatform/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:rsms:clientPlatform:list', 'monitor', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @cp_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND path = 'clientPlatform' AND menu_type = 'C');
SET @cp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'clientPlatform' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:clientPlatform:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 3.3 定位 / 创建页面：上报车辆（C，父级=国地标，order_num=3）
-- ------------------------------------------------------------
SET @vehicle_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'vehicle' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:vehicle:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '上报车辆', 'Reported Vehicles', @rsms_root, 3, 'vehicle', 'iov/rsms/vehicle/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:rsms:vehicle:list', 'car-front', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @vehicle_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND path = 'vehicle' AND menu_type = 'C');
SET @vehicle_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'vehicle' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:vehicle:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 3.4 定位 / 创建页面：国标消息历史（C，父级=国地标，order_num=4）
-- ------------------------------------------------------------
SET @message_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'message' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:message:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标消息历史', 'National Standard Message History', @rsms_root, 4, 'message', 'iov/rsms/message/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:rsms:message:list', 'history', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @message_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND path = 'message' AND menu_type = 'C');
SET @message_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'message' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:message:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 3.5 定位 / 创建页面：国标报警历史（C，父级=国地标，order_num=5）
-- ------------------------------------------------------------
SET @alarm_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'alarm' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:alarm:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标报警历史', 'National Standard Alarm History', @rsms_root, 5, 'alarm', 'iov/rsms/alarm/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:rsms:alarm:list', 'triangle-alert', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @alarm_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND path = 'alarm' AND menu_type = 'C');
SET @alarm_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'alarm' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:alarm:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 3.6 定位 / 创建页面：国标检测报告（C，父级=国地标，order_num=6）
-- ------------------------------------------------------------
SET @report_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'report' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:report:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标检测报告', 'National Standard Test Reports', @rsms_root, 6, 'report', 'iov/rsms/report/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:rsms:report:list', 'file-check', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @report_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND path = 'report' AND menu_type = 'C');
SET @report_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND path = 'report' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'iov:rsms:report:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 4. 定位 / 创建 25 个按钮权限（F，父级=各自页面）
-- ------------------------------------------------------------

-- 4.1 服务端平台页面：5 个按钮
SET @btn_serverPlatform_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:query'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务端平台查询', 'Server Platform Query', @sp_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:serverPlatform:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @sp_page IS NOT NULL
  AND @btn_serverPlatform_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:serverPlatform:query');
SET @btn_serverPlatform_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:query'
                  ORDER BY menu_id LIMIT 1);
SET @btn_serverPlatform_add = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:add'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务端平台新增', 'Server Platform Add', @sp_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:serverPlatform:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @sp_page IS NOT NULL
  AND @btn_serverPlatform_add IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:serverPlatform:add');
SET @btn_serverPlatform_add = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:add'
                  ORDER BY menu_id LIMIT 1);
SET @btn_serverPlatform_edit = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:edit'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务端平台修改', 'Server Platform Edit', @sp_page, 3, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:serverPlatform:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @sp_page IS NOT NULL
  AND @btn_serverPlatform_edit IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:serverPlatform:edit');
SET @btn_serverPlatform_edit = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:edit'
                  ORDER BY menu_id LIMIT 1);
SET @btn_serverPlatform_delete = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:delete'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务端平台删除', 'Server Platform Delete', @sp_page, 4, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:serverPlatform:delete', '#', 'admin', sysdate()
FROM DUAL
WHERE @sp_page IS NOT NULL
  AND @btn_serverPlatform_delete IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:serverPlatform:delete');
SET @btn_serverPlatform_delete = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:delete'
                  ORDER BY menu_id LIMIT 1);
SET @btn_serverPlatform_test = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:test'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务端平台测试', 'Server Platform Test', @sp_page, 5, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:serverPlatform:test', '#', 'admin', sysdate()
FROM DUAL
WHERE @sp_page IS NOT NULL
  AND @btn_serverPlatform_test IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:serverPlatform:test');
SET @btn_serverPlatform_test = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:serverPlatform:test'
                  ORDER BY menu_id LIMIT 1);

-- 4.2 客户端平台页面：5 个按钮
SET @btn_clientPlatform_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:query'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '客户端平台查询', 'Client Platform Query', @cp_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:clientPlatform:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @cp_page IS NOT NULL
  AND @btn_clientPlatform_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:clientPlatform:query');
SET @btn_clientPlatform_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:query'
                  ORDER BY menu_id LIMIT 1);
SET @btn_clientPlatform_add = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:add'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '客户端平台新增', 'Client Platform Add', @cp_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:clientPlatform:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @cp_page IS NOT NULL
  AND @btn_clientPlatform_add IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:clientPlatform:add');
SET @btn_clientPlatform_add = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:add'
                  ORDER BY menu_id LIMIT 1);
SET @btn_clientPlatform_edit = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:edit'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '客户端平台修改', 'Client Platform Edit', @cp_page, 3, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:clientPlatform:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @cp_page IS NOT NULL
  AND @btn_clientPlatform_edit IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:clientPlatform:edit');
SET @btn_clientPlatform_edit = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:edit'
                  ORDER BY menu_id LIMIT 1);
SET @btn_clientPlatform_delete = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:delete'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '客户端平台删除', 'Client Platform Delete', @cp_page, 4, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:clientPlatform:delete', '#', 'admin', sysdate()
FROM DUAL
WHERE @cp_page IS NOT NULL
  AND @btn_clientPlatform_delete IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:clientPlatform:delete');
SET @btn_clientPlatform_delete = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:delete'
                  ORDER BY menu_id LIMIT 1);
SET @btn_clientPlatform_test = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:test'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '客户端平台测试', 'Client Platform Test', @cp_page, 5, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:clientPlatform:test', '#', 'admin', sysdate()
FROM DUAL
WHERE @cp_page IS NOT NULL
  AND @btn_clientPlatform_test IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:clientPlatform:test');
SET @btn_clientPlatform_test = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:clientPlatform:test'
                  ORDER BY menu_id LIMIT 1);

-- 4.3 上报车辆页面：4 个按钮
SET @btn_vehicle_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:vehicle:query'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '上报车辆查询', 'Reported Vehicle Query', @vehicle_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:vehicle:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @vehicle_page IS NOT NULL
  AND @btn_vehicle_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:vehicle:query');
SET @btn_vehicle_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:vehicle:query'
                  ORDER BY menu_id LIMIT 1);
SET @btn_vehicle_add = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:vehicle:add'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '上报车辆新增', 'Reported Vehicle Add', @vehicle_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:vehicle:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @vehicle_page IS NOT NULL
  AND @btn_vehicle_add IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:vehicle:add');
SET @btn_vehicle_add = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:vehicle:add'
                  ORDER BY menu_id LIMIT 1);
SET @btn_vehicle_edit = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:vehicle:edit'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '上报车辆修改', 'Reported Vehicle Edit', @vehicle_page, 3, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:vehicle:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @vehicle_page IS NOT NULL
  AND @btn_vehicle_edit IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:vehicle:edit');
SET @btn_vehicle_edit = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:vehicle:edit'
                  ORDER BY menu_id LIMIT 1);
SET @btn_vehicle_export = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:vehicle:export'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '上报车辆导出', 'Reported Vehicle Export', @vehicle_page, 4, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:vehicle:export', '#', 'admin', sysdate()
FROM DUAL
WHERE @vehicle_page IS NOT NULL
  AND @btn_vehicle_export IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:vehicle:export');
SET @btn_vehicle_export = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:vehicle:export'
                  ORDER BY menu_id LIMIT 1);

-- 4.4 国标消息历史页面：3 个按钮
SET @btn_message_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:message:query'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标消息查询', 'National Standard Message Query', @message_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:message:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @message_page IS NOT NULL
  AND @btn_message_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:message:query');
SET @btn_message_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:message:query'
                  ORDER BY menu_id LIMIT 1);
SET @btn_message_resend = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:message:resend'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标消息补报', 'National Standard Message Resend', @message_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:message:resend', '#', 'admin', sysdate()
FROM DUAL
WHERE @message_page IS NOT NULL
  AND @btn_message_resend IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:message:resend');
SET @btn_message_resend = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:message:resend'
                  ORDER BY menu_id LIMIT 1);
SET @btn_message_export = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:message:export'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标消息导出', 'National Standard Message Export', @message_page, 3, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:message:export', '#', 'admin', sysdate()
FROM DUAL
WHERE @message_page IS NOT NULL
  AND @btn_message_export IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:message:export');
SET @btn_message_export = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:message:export'
                  ORDER BY menu_id LIMIT 1);

-- 4.5 国标报警历史页面：3 个按钮
SET @btn_alarm_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:alarm:query'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标报警查询', 'National Standard Alarm Query', @alarm_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:alarm:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @alarm_page IS NOT NULL
  AND @btn_alarm_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:alarm:query');
SET @btn_alarm_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:alarm:query'
                  ORDER BY menu_id LIMIT 1);
SET @btn_alarm_handle = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:alarm:handle'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标报警处理', 'National Standard Alarm Handle', @alarm_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:alarm:handle', '#', 'admin', sysdate()
FROM DUAL
WHERE @alarm_page IS NOT NULL
  AND @btn_alarm_handle IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:alarm:handle');
SET @btn_alarm_handle = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:alarm:handle'
                  ORDER BY menu_id LIMIT 1);
SET @btn_alarm_export = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:alarm:export'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标报警导出', 'National Standard Alarm Export', @alarm_page, 3, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:alarm:export', '#', 'admin', sysdate()
FROM DUAL
WHERE @alarm_page IS NOT NULL
  AND @btn_alarm_export IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:alarm:export');
SET @btn_alarm_export = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:alarm:export'
                  ORDER BY menu_id LIMIT 1);

-- 4.6 国标检测报告页面：5 个按钮
SET @btn_report_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:query'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标检测报告查询', 'National Standard Report Query', @report_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:report:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @report_page IS NOT NULL
  AND @btn_report_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:report:query');
SET @btn_report_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:query'
                  ORDER BY menu_id LIMIT 1);
SET @btn_report_add = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:add'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标检测报告新增', 'National Standard Report Add', @report_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:report:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @report_page IS NOT NULL
  AND @btn_report_add IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:report:add');
SET @btn_report_add = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:add'
                  ORDER BY menu_id LIMIT 1);
SET @btn_report_edit = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:edit'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标检测报告修改', 'National Standard Report Edit', @report_page, 3, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:report:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @report_page IS NOT NULL
  AND @btn_report_edit IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:report:edit');
SET @btn_report_edit = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:edit'
                  ORDER BY menu_id LIMIT 1);
SET @btn_report_delete = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:delete'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标检测报告删除', 'National Standard Report Delete', @report_page, 4, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:report:delete', '#', 'admin', sysdate()
FROM DUAL
WHERE @report_page IS NOT NULL
  AND @btn_report_delete IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:report:delete');
SET @btn_report_delete = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:delete'
                  ORDER BY menu_id LIMIT 1);
SET @btn_report_export = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:export'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标检测报告导出', 'National Standard Report Export', @report_page, 5, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:report:export', '#', 'admin', sysdate()
FROM DUAL
WHERE @report_page IS NOT NULL
  AND @btn_report_export IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:rsms:report:export');
SET @btn_report_export = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'iov:rsms:report:export'
                  ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 5. 英文名回填：仅空值回填，不覆盖既有非空值，不改其他字段
-- ------------------------------------------------------------
UPDATE sys_menu SET menu_name_en = 'National & Local Standards'
WHERE menu_id = @rsms_root AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Server Platform'
WHERE menu_id = @sp_page AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Client Platform'
WHERE menu_id = @cp_page AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Reported Vehicles'
WHERE menu_id = @vehicle_page AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Message History'
WHERE menu_id = @message_page AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Alarm History'
WHERE menu_id = @alarm_page AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Test Reports'
WHERE menu_id = @report_page AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Server Platform Query'
WHERE menu_id = @btn_serverPlatform_query AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Server Platform Add'
WHERE menu_id = @btn_serverPlatform_add AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Server Platform Edit'
WHERE menu_id = @btn_serverPlatform_edit AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Server Platform Delete'
WHERE menu_id = @btn_serverPlatform_delete AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Server Platform Test'
WHERE menu_id = @btn_serverPlatform_test AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Client Platform Query'
WHERE menu_id = @btn_clientPlatform_query AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Client Platform Add'
WHERE menu_id = @btn_clientPlatform_add AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Client Platform Edit'
WHERE menu_id = @btn_clientPlatform_edit AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Client Platform Delete'
WHERE menu_id = @btn_clientPlatform_delete AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Client Platform Test'
WHERE menu_id = @btn_clientPlatform_test AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Reported Vehicle Query'
WHERE menu_id = @btn_vehicle_query AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Reported Vehicle Add'
WHERE menu_id = @btn_vehicle_add AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Reported Vehicle Edit'
WHERE menu_id = @btn_vehicle_edit AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'Reported Vehicle Export'
WHERE menu_id = @btn_vehicle_export AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Message Query'
WHERE menu_id = @btn_message_query AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Message Resend'
WHERE menu_id = @btn_message_resend AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Message Export'
WHERE menu_id = @btn_message_export AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Alarm Query'
WHERE menu_id = @btn_alarm_query AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Alarm Handle'
WHERE menu_id = @btn_alarm_handle AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Alarm Export'
WHERE menu_id = @btn_alarm_export AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Report Query'
WHERE menu_id = @btn_report_query AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Report Add'
WHERE menu_id = @btn_report_add AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Report Edit'
WHERE menu_id = @btn_report_edit AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Report Delete'
WHERE menu_id = @btn_report_delete AND (menu_name_en IS NULL OR menu_name_en = '');
UPDATE sys_menu SET menu_name_en = 'National Standard Report Export'
WHERE menu_id = @btn_report_export AND (menu_name_en IS NULL OR menu_name_en = '');

-- ------------------------------------------------------------
-- 6. 授权（幂等 INSERT IGNORE，不回收、不修改既有授权行）
-- ------------------------------------------------------------
-- 6.1 超级管理员（1）/超级用户（100）兜底：车联管理 + 国地标 + 6 页面 + 25 按钮
--     车联管理/国地标缺失时跳过授权；不向 common(2) 或其他无关角色自动扩散
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.menu_id IN (@iov_root, @rsms_root, @sp_page, @cp_page, @vehicle_page, @message_page, @alarm_page, @report_page, @btn_serverPlatform_query, @btn_serverPlatform_add, @btn_serverPlatform_edit, @btn_serverPlatform_delete, @btn_serverPlatform_test, @btn_clientPlatform_query, @btn_clientPlatform_add, @btn_clientPlatform_edit, @btn_clientPlatform_delete, @btn_clientPlatform_test, @btn_vehicle_query, @btn_vehicle_add, @btn_vehicle_edit, @btn_vehicle_export, @btn_message_query, @btn_message_resend, @btn_message_export, @btn_alarm_query, @btn_alarm_handle, @btn_alarm_export, @btn_report_query, @btn_report_add, @btn_report_edit, @btn_report_delete, @btn_report_export)
WHERE r.role_id IN (1, 100)
  AND @iov_root IS NOT NULL
  AND @rsms_root IS NOT NULL;

-- 6.2 已直接拥有页面或任一按钮的角色补齐对应页面（按钮必须挂在可见页面下）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @sp_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @sp_page IS NOT NULL
  AND rm.role_id <> 2
  AND m.perms IN ('iov:rsms:serverPlatform:list',
                      'iov:rsms:serverPlatform:query',
                      'iov:rsms:serverPlatform:add',
                      'iov:rsms:serverPlatform:edit',
                      'iov:rsms:serverPlatform:delete',
                      'iov:rsms:serverPlatform:test');
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @cp_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @cp_page IS NOT NULL
  AND rm.role_id <> 2
  AND m.perms IN ('iov:rsms:clientPlatform:list',
                      'iov:rsms:clientPlatform:query',
                      'iov:rsms:clientPlatform:add',
                      'iov:rsms:clientPlatform:edit',
                      'iov:rsms:clientPlatform:delete',
                      'iov:rsms:clientPlatform:test');
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @vehicle_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @vehicle_page IS NOT NULL
  AND rm.role_id <> 2
  AND m.perms IN ('iov:rsms:vehicle:list',
                      'iov:rsms:vehicle:query',
                      'iov:rsms:vehicle:add',
                      'iov:rsms:vehicle:edit',
                      'iov:rsms:vehicle:export');
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @message_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @message_page IS NOT NULL
  AND rm.role_id <> 2
  AND m.perms IN ('iov:rsms:message:list',
                      'iov:rsms:message:query',
                      'iov:rsms:message:resend',
                      'iov:rsms:message:export');
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @alarm_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @alarm_page IS NOT NULL
  AND rm.role_id <> 2
  AND m.perms IN ('iov:rsms:alarm:list',
                      'iov:rsms:alarm:query',
                      'iov:rsms:alarm:handle',
                      'iov:rsms:alarm:export');
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @report_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @report_page IS NOT NULL
  AND rm.role_id <> 2
  AND m.perms IN ('iov:rsms:report:list',
                      'iov:rsms:report:query',
                      'iov:rsms:report:add',
                      'iov:rsms:report:edit',
                      'iov:rsms:report:delete',
                      'iov:rsms:report:export');

-- 6.3 已直接拥有目标页面/按钮的角色补齐「国地标」目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @rsms_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @rsms_root IS NOT NULL
  AND rm.role_id <> 2
  AND (m.menu_id IN (@sp_page, @cp_page, @vehicle_page, @message_page, @alarm_page, @report_page, @btn_serverPlatform_query, @btn_serverPlatform_add, @btn_serverPlatform_edit, @btn_serverPlatform_delete, @btn_serverPlatform_test, @btn_clientPlatform_query, @btn_clientPlatform_add, @btn_clientPlatform_edit, @btn_clientPlatform_delete, @btn_clientPlatform_test, @btn_vehicle_query, @btn_vehicle_add, @btn_vehicle_edit, @btn_vehicle_export, @btn_message_query, @btn_message_resend, @btn_message_export, @btn_alarm_query, @btn_alarm_handle, @btn_alarm_export, @btn_report_query, @btn_report_add, @btn_report_edit, @btn_report_delete, @btn_report_export)
       OR m.perms IN ('iov:rsms:serverPlatform:list',
                      'iov:rsms:clientPlatform:list',
                      'iov:rsms:vehicle:list',
                      'iov:rsms:message:list',
                      'iov:rsms:alarm:list',
                      'iov:rsms:report:list',
                      'iov:rsms:serverPlatform:query',
                      'iov:rsms:serverPlatform:add',
                      'iov:rsms:serverPlatform:edit',
                      'iov:rsms:serverPlatform:delete',
                      'iov:rsms:serverPlatform:test',
                      'iov:rsms:clientPlatform:query',
                      'iov:rsms:clientPlatform:add',
                      'iov:rsms:clientPlatform:edit',
                      'iov:rsms:clientPlatform:delete',
                      'iov:rsms:clientPlatform:test',
                      'iov:rsms:vehicle:query',
                      'iov:rsms:vehicle:add',
                      'iov:rsms:vehicle:edit',
                      'iov:rsms:vehicle:export',
                      'iov:rsms:message:query',
                      'iov:rsms:message:resend',
                      'iov:rsms:message:export',
                      'iov:rsms:alarm:query',
                      'iov:rsms:alarm:handle',
                      'iov:rsms:alarm:export',
                      'iov:rsms:report:query',
                      'iov:rsms:report:add',
                      'iov:rsms:report:edit',
                      'iov:rsms:report:delete',
                      'iov:rsms:report:export'));

-- 6.4 已直接拥有目标页面/按钮的角色补齐「车联管理」一级目录（完整上级链路）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @iov_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @iov_root IS NOT NULL
  AND rm.role_id <> 2
  AND (m.menu_id IN (@sp_page, @cp_page, @vehicle_page, @message_page, @alarm_page, @report_page, @btn_serverPlatform_query, @btn_serverPlatform_add, @btn_serverPlatform_edit, @btn_serverPlatform_delete, @btn_serverPlatform_test, @btn_clientPlatform_query, @btn_clientPlatform_add, @btn_clientPlatform_edit, @btn_clientPlatform_delete, @btn_clientPlatform_test, @btn_vehicle_query, @btn_vehicle_add, @btn_vehicle_edit, @btn_vehicle_export, @btn_message_query, @btn_message_resend, @btn_message_export, @btn_alarm_query, @btn_alarm_handle, @btn_alarm_export, @btn_report_query, @btn_report_add, @btn_report_edit, @btn_report_delete, @btn_report_export)
       OR m.perms IN ('iov:rsms:serverPlatform:list',
                      'iov:rsms:clientPlatform:list',
                      'iov:rsms:vehicle:list',
                      'iov:rsms:message:list',
                      'iov:rsms:alarm:list',
                      'iov:rsms:report:list',
                      'iov:rsms:serverPlatform:query',
                      'iov:rsms:serverPlatform:add',
                      'iov:rsms:serverPlatform:edit',
                      'iov:rsms:serverPlatform:delete',
                      'iov:rsms:serverPlatform:test',
                      'iov:rsms:clientPlatform:query',
                      'iov:rsms:clientPlatform:add',
                      'iov:rsms:clientPlatform:edit',
                      'iov:rsms:clientPlatform:delete',
                      'iov:rsms:clientPlatform:test',
                      'iov:rsms:vehicle:query',
                      'iov:rsms:vehicle:add',
                      'iov:rsms:vehicle:edit',
                      'iov:rsms:vehicle:export',
                      'iov:rsms:message:query',
                      'iov:rsms:message:resend',
                      'iov:rsms:message:export',
                      'iov:rsms:alarm:query',
                      'iov:rsms:alarm:handle',
                      'iov:rsms:alarm:export',
                      'iov:rsms:report:query',
                      'iov:rsms:report:add',
                      'iov:rsms:report:edit',
                      'iov:rsms:report:delete',
                      'iov:rsms:report:export'));

-- ============================================================
-- 迁移后期望的国地标菜单（用于人工核对）
--   车联管理（M，path=iov）
--     / 国地标（M，path=rsms，order_num=车联管理子节点最大+1）
--       / 服务端平台（C，1，serverPlatform，iov/rsms/serverPlatform/index，iov:rsms:serverPlatform:list）
--         / 查询 query、新增 add、修改 edit、删除 delete、测试 test（F，1~5）
--       / 客户端平台（C，2，clientPlatform，iov/rsms/clientPlatform/index，iov:rsms:clientPlatform:list）
--         / 查询 query、新增 add、修改 edit、删除 delete、测试 test（F，1~5）
--       / 上报车辆（C，3，vehicle，iov/rsms/vehicle/index，iov:rsms:vehicle:list）
--         / 查询 query、新增 add、修改 edit、导出 export（F，1~4）
--       / 国标消息历史（C，4，message，iov/rsms/message/index，iov:rsms:message:list）
--         / 查询 query、补报 resend、导出 export（F，1~3）
--       / 国标报警历史（C，5，alarm，iov/rsms/alarm/index，iov:rsms:alarm:list）
--         / 查询 query、处理 handle、导出 export（F，1~3）
--       / 国标检测报告（C，6，report，iov/rsms/report/index，iov:rsms:report:list）
--         / 查询 query、新增 add、修改 edit、删除 delete、导出 export（F，1~5）
--   节点：1 目录 + 6 页面 + 25 按钮 = 32；权限码 31 条（6 list + 25 按钮）
--   授权：role 1/100 兜底 32 节点 + 车联管理 = 33 节点；
--         既有目标页面/按钮角色补齐页面/国地标/车联管理链路；
--         common(2) 与其他无关角色不扩权，既有授权保留
-- ============================================================
