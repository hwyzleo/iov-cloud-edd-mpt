-- ============================================================
-- EDD-MPT：国地标监管菜单组件路径修复与旧重复节点停用（Flyway V47）
-- （EDD-MPT-REQ/DSN-CR-014，VFR-12-004，生产问题修复）
-- ============================================================
-- 背景：
--   生产 V46 按「父级+path/perms 定位，已存在保留原字段」执行时，复用了旧历史节点
--   2173(serverPlatform)/2174(clientPlatform)，其 component 为旧小写路径
--   `iov/rsms/serverplatform/index`、`iov/rsms/clientplatform/index`；新 MPT-UI 页面
--   实际目录为 camelCase `iov/rsms/serverPlatform/index`、`iov/rsms/clientPlatform/index`，
--   Linux 大小写敏感导致两页打不开；其余四类旧节点（reportVehicle/vehicleGbMessage/
--   vehicleGbAlarm/gbInspectionReport）与 V46 新建四页面重复且旧 component 失效。
-- 本脚本（纯 DML、幂等、不改历史脚本 V46、不硬编码 menu_id）：
--   1) 修正国地标下六个共享契约页面的 component/path/perms/order_num/visible/status，
--      使 服务端平台/客户端平台 使用 camelCase 组件路径并排在前两位；
--   2) 停用（visible='1', status='1'）国地标下旧历史重复页面（保留原 ID/字段/权限/
--      授权关系，不删除、不改写 path/component/perms，不回收任何授权）；
--   3) 兜底确保 admin(1)/SuperUser(100) 拥有目录+六页面+25 按钮及上级链路授权，
--      不扩权 common(2)，不回收既有授权；
--   4) 重复执行无副作用，不产生新节点。
-- 注意：菜单/权限在登录时下发，执行后需重新登录或清理登录缓存。
-- ============================================================

-- 定位车联管理目录（不硬编码 menu_id）
SET @iov_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND path = 'iov' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND menu_name = '车联管理' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

-- 定位国地标目录
SET @rsms_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND path = 'rsms' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND menu_name = '国地标' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 1. 定位六个共享契约页面（优先按父级+perms，兼容旧 path 大小写/旧 path 复用）
-- ------------------------------------------------------------
SET @sp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND (perms = 'iov:rsms:serverPlatform:list' OR path = 'serverPlatform')
     ORDER BY CASE WHEN perms = 'iov:rsms:serverPlatform:list' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C' AND path = 'serverplatform'
     ORDER BY menu_id LIMIT 1)
);
SET @cp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND (perms = 'iov:rsms:clientPlatform:list' OR path = 'clientPlatform')
     ORDER BY CASE WHEN perms = 'iov:rsms:clientPlatform:list' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C' AND path = 'clientplatform'
     ORDER BY menu_id LIMIT 1)
);
SET @vehicle_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND (perms = 'iov:rsms:vehicle:list' OR path = 'vehicle')
     ORDER BY CASE WHEN perms = 'iov:rsms:vehicle:list' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);
SET @message_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND (perms = 'iov:rsms:message:list' OR path = 'message')
     ORDER BY CASE WHEN perms = 'iov:rsms:message:list' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);
SET @alarm_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND (perms = 'iov:rsms:alarm:list' OR path = 'alarm')
     ORDER BY CASE WHEN perms = 'iov:rsms:alarm:list' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);
SET @report_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND (perms = 'iov:rsms:report:list' OR path = 'report')
     ORDER BY CASE WHEN perms = 'iov:rsms:report:list' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 2. 修正六页面 component/path/perms/order_num/visible/status（幂等）
-- ------------------------------------------------------------
UPDATE sys_menu
SET component = 'iov/rsms/serverPlatform/index',
    path = 'serverPlatform',
    perms = 'iov:rsms:serverPlatform:list',
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'Server Platform' ELSE menu_name_en END,
    order_num = 1,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL
  AND menu_id = @sp_page
  AND menu_type = 'C'
  AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/clientPlatform/index',
    path = 'clientPlatform',
    perms = 'iov:rsms:clientPlatform:list',
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'Client Platform' ELSE menu_name_en END,
    order_num = 2,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL
  AND menu_id = @cp_page
  AND menu_type = 'C'
  AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/vehicle/index',
    path = 'vehicle',
    perms = 'iov:rsms:vehicle:list',
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'Reported Vehicles' ELSE menu_name_en END,
    order_num = 3,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL
  AND menu_id = @vehicle_page
  AND menu_type = 'C'
  AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/message/index',
    path = 'message',
    perms = 'iov:rsms:message:list',
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'National Standard Message History' ELSE menu_name_en END,
    order_num = 4,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL
  AND menu_id = @message_page
  AND menu_type = 'C'
  AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/alarm/index',
    path = 'alarm',
    perms = 'iov:rsms:alarm:list',
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'National Standard Alarm History' ELSE menu_name_en END,
    order_num = 5,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL
  AND menu_id = @alarm_page
  AND menu_type = 'C'
  AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/report/index',
    path = 'report',
    perms = 'iov:rsms:report:list',
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'National Standard Test Reports' ELSE menu_name_en END,
    order_num = 6,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL
  AND menu_id = @report_page
  AND menu_type = 'C'
  AND parent_id = @rsms_root;

-- ------------------------------------------------------------
-- 3. 停用旧历史重复页面（保留原 ID/字段/权限/授权关系，不删除、不改 path/perms）
--    reportVehicle / vehicleGbMessage / vehicleGbAlarm / gbInspectionReport
-- ------------------------------------------------------------
UPDATE sys_menu
SET visible = '1',
    status = '1'
WHERE @rsms_root IS NOT NULL
  AND parent_id = @rsms_root
  AND menu_type = 'C'
  AND path IN ('reportVehicle', 'vehicleGbMessage', 'vehicleGbAlarm', 'gbInspectionReport');

-- 兼容旧路径大小写变体（如存在）
UPDATE sys_menu
SET visible = '1',
    status = '1'
WHERE @rsms_root IS NOT NULL
  AND parent_id = @rsms_root
  AND menu_type = 'C'
  AND LOWER(path) IN ('reportvehicle', 'vehiclegbmessage', 'vehiclegbalarm', 'gbinspectionreport')
  AND menu_id NOT IN (@vehicle_page, @message_page, @alarm_page, @report_page);

-- ------------------------------------------------------------
-- 4. 兜底授权：admin(1)/SuperUser(100) 拥有目录+六页面+25 按钮及上级链路
--    INSERT IGNORE 幂等；不扩权 common(2)，不回收任何既有授权
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM (
    SELECT 1 AS role_id
    UNION ALL
    SELECT 100 AS role_id
) r
JOIN sys_menu m
  ON m.menu_id IN (@iov_root, @rsms_root, @sp_page, @cp_page, @vehicle_page,
                   @message_page, @alarm_page, @report_page)
  OR (m.menu_type = 'F' AND m.parent_id IN (@sp_page, @cp_page, @vehicle_page,
                                            @message_page, @alarm_page, @report_page))
WHERE @rsms_root IS NOT NULL
  AND @iov_root IS NOT NULL
  AND m.menu_id IS NOT NULL;
