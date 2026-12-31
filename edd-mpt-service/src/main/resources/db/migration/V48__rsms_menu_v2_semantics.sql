-- ============================================================
-- EDD-MPT：国地标监管菜单新语义配套修正（Flyway V48）
-- （EDD-MPT-REQ/DSN-CR-014 修订，VFR-12-004，纯 DML 幂等）
-- ============================================================
-- 语义基线（GB/T 32960 / 共享契约 v2 第 6 节）：
--   「服务端平台」= 数据接收方 / 国标、地标、企标监管平台配置；
--   「客户端平台」= 数据发送方 / 企业侧客户端实例配置。
--   菜单名称沿用既有「服务端平台」「客户端平台」（不改写既有非空名称），
--   仅对空值做中文/英文名回填；31 个权限点保持不变。
-- 本脚本：
--   1) 定位「车联管理」→「国地标」目录（缺失且在车联管理存在时防御性补建）；
--   2) 确保国地标下六个 canonical 页面（C）存在并具有正确
--      component/path/perms/order_num(1~6)/visible=0/status=0，且每个 canonical
--      权限仅对应一个可见页面；
--   3) 旧历史重复节点（reportVehicle/vehicleGbMessage/vehicleGbAlarm/
--      gbInspectionReport 或旧 perms/旧路径变体）保持停用 visible=1/status=1，
--      保留原 ID/字段/perms/授权，不删除、不改写旧节点其他字段；
--   4) 确保 25 个 canonical 按钮（F）挂在对应 canonical 页面下（缺失才补建，
--      已有则校正父级/顺序为 canonical 值）；
--   5) 角色 1（admin）/100（SuperUser）兜底授予：车联管理 + 国地标 + 六页面 +
--      25 按钮（候选完整上级链路），INSERT IGNORE 幂等；不扩权 common(2)、
--      不扩权其他无关角色、不回收任何既有授权；
--   6) 全部语句可重复执行，无 DDL、无硬编码 menu_id、不修改历史脚本 V46/V47。
-- 注意：菜单/权限在登录时下发，执行后需重新登录或清理登录缓存。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位 / 防御性补建目录
-- ------------------------------------------------------------
SET @iov_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND path = 'iov' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND menu_name = '车联管理' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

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

UPDATE sys_menu
SET menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '国地标' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'National & Local Standards' ELSE menu_name_en END
WHERE @rsms_root IS NOT NULL
  AND menu_id = @rsms_root;

-- ------------------------------------------------------------
-- 2. 定位六个 canonical 页面
--    优先：国地标下 path + perms 均为 canonical 的页面（优先启用态）
--    次选：国地标下 perms 为 canonical 的页面（修复残留 path/component 漂移）
--    不复用旧 perms/旧 path 的历史重复节点；缺失时在国地标下补建 canonical 页面
-- ------------------------------------------------------------
SET @sp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'serverPlatform' AND perms = 'iov:rsms:serverPlatform:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:serverPlatform:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务端平台', 'Server Platform', @rsms_root, 1, 'serverPlatform', 'iov/rsms/serverPlatform/index',
       NULL, '', 1, 0, 'C', '0', '0', 'iov:rsms:serverPlatform:list', 'server', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @sp_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND menu_type = 'C'
                    AND path = 'serverPlatform' AND perms = 'iov:rsms:serverPlatform:list');
SET @sp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'serverPlatform' AND perms = 'iov:rsms:serverPlatform:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:serverPlatform:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

SET @cp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'clientPlatform' AND perms = 'iov:rsms:clientPlatform:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:clientPlatform:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '客户端平台', 'Client Platform', @rsms_root, 2, 'clientPlatform', 'iov/rsms/clientPlatform/index',
       NULL, '', 1, 0, 'C', '0', '0', 'iov:rsms:clientPlatform:list', 'monitor', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @cp_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND menu_type = 'C'
                    AND path = 'clientPlatform' AND perms = 'iov:rsms:clientPlatform:list');
SET @cp_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'clientPlatform' AND perms = 'iov:rsms:clientPlatform:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:clientPlatform:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

SET @vehicle_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'vehicle' AND perms = 'iov:rsms:vehicle:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:vehicle:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '上报车辆', 'Reported Vehicles', @rsms_root, 3, 'vehicle', 'iov/rsms/vehicle/index',
       NULL, '', 1, 0, 'C', '0', '0', 'iov:rsms:vehicle:list', 'car-front', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @vehicle_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND menu_type = 'C'
                    AND path = 'vehicle' AND perms = 'iov:rsms:vehicle:list');
SET @vehicle_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'vehicle' AND perms = 'iov:rsms:vehicle:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:vehicle:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

SET @message_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'message' AND perms = 'iov:rsms:message:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:message:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标消息历史', 'National Standard Message History', @rsms_root, 4, 'message', 'iov/rsms/message/index',
       NULL, '', 1, 0, 'C', '0', '0', 'iov:rsms:message:list', 'history', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @message_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND menu_type = 'C'
                    AND path = 'message' AND perms = 'iov:rsms:message:list');
SET @message_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'message' AND perms = 'iov:rsms:message:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:message:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

SET @alarm_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'alarm' AND perms = 'iov:rsms:alarm:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:alarm:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标报警历史', 'National Standard Alarm History', @rsms_root, 5, 'alarm', 'iov/rsms/alarm/index',
       NULL, '', 1, 0, 'C', '0', '0', 'iov:rsms:alarm:list', 'triangle-alert', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @alarm_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND menu_type = 'C'
                    AND path = 'alarm' AND perms = 'iov:rsms:alarm:list');
SET @alarm_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'alarm' AND perms = 'iov:rsms:alarm:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:alarm:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

SET @report_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'report' AND perms = 'iov:rsms:report:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:report:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国标检测报告', 'National Standard Test Reports', @rsms_root, 6, 'report', 'iov/rsms/report/index',
       NULL, '', 1, 0, 'C', '0', '0', 'iov:rsms:report:list', 'file-check', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @report_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND menu_type = 'C'
                    AND path = 'report' AND perms = 'iov:rsms:report:list');
SET @report_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'report' AND perms = 'iov:rsms:report:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:report:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 3. 校正六个 canonical 页面（名称非空则保留，仅空值回填）
-- ------------------------------------------------------------
UPDATE sys_menu
SET component = 'iov/rsms/serverPlatform/index',
    path = 'serverPlatform',
    perms = 'iov:rsms:serverPlatform:list',
    menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '服务端平台' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'Server Platform' ELSE menu_name_en END,
    order_num = 1,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL AND @sp_page IS NOT NULL
  AND menu_id = @sp_page AND menu_type = 'C' AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/clientPlatform/index',
    path = 'clientPlatform',
    perms = 'iov:rsms:clientPlatform:list',
    menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '客户端平台' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'Client Platform' ELSE menu_name_en END,
    order_num = 2,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL AND @cp_page IS NOT NULL
  AND menu_id = @cp_page AND menu_type = 'C' AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/vehicle/index',
    path = 'vehicle',
    perms = 'iov:rsms:vehicle:list',
    menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '上报车辆' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'Reported Vehicles' ELSE menu_name_en END,
    order_num = 3,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL AND @vehicle_page IS NOT NULL
  AND menu_id = @vehicle_page AND menu_type = 'C' AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/message/index',
    path = 'message',
    perms = 'iov:rsms:message:list',
    menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '国标消息历史' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'National Standard Message History' ELSE menu_name_en END,
    order_num = 4,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL AND @message_page IS NOT NULL
  AND menu_id = @message_page AND menu_type = 'C' AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/alarm/index',
    path = 'alarm',
    perms = 'iov:rsms:alarm:list',
    menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '国标报警历史' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'National Standard Alarm History' ELSE menu_name_en END,
    order_num = 5,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL AND @alarm_page IS NOT NULL
  AND menu_id = @alarm_page AND menu_type = 'C' AND parent_id = @rsms_root;

UPDATE sys_menu
SET component = 'iov/rsms/report/index',
    path = 'report',
    perms = 'iov:rsms:report:list',
    menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '国标检测报告' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'National Standard Test Reports' ELSE menu_name_en END,
    order_num = 6,
    visible = '0',
    status = '0'
WHERE @rsms_root IS NOT NULL AND @report_page IS NOT NULL
  AND menu_id = @report_page AND menu_type = 'C' AND parent_id = @rsms_root;

-- ------------------------------------------------------------
-- 4. 保持旧历史重复页面停用（visible=1/status=1；仅改状态，保留 ID/字段/perms/授权）
--    覆盖旧路径 reportVehicle/vehicleGbMessage/vehicleGbAlarm/gbInspectionReport、
--    旧 perms（任意 iov:rsms:* 的非 canonical 页面）及旧路径大小写变体/重复 canonical
-- ------------------------------------------------------------
UPDATE sys_menu
SET visible = '1',
    status = '1'
WHERE @rsms_root IS NOT NULL
  AND parent_id = @rsms_root
  AND menu_type = 'C'
  AND @sp_page IS NOT NULL AND @cp_page IS NOT NULL
  AND @vehicle_page IS NOT NULL AND @message_page IS NOT NULL
  AND @alarm_page IS NOT NULL AND @report_page IS NOT NULL
  AND menu_id NOT IN (@sp_page, @cp_page, @vehicle_page, @message_page, @alarm_page, @report_page)
  AND (
      LOWER(COALESCE(path, '')) IN ('reportvehicle', 'vehiclegbmessage', 'vehiclegbalarm',
                                    'gbinspectionreport', 'serverplatform', 'clientplatform')
      OR COALESCE(path, '') IN ('serverPlatform', 'clientPlatform', 'vehicle', 'message', 'alarm', 'report')
      OR COALESCE(perms, '') LIKE 'iov:rsms:%'
      OR LOWER(COALESCE(perms, '')) LIKE 'iov:rsms:%'
  );

-- ------------------------------------------------------------
-- 5. 确保 25 个 canonical 按钮存在且挂在对应 canonical 页面下
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT b.menu_name, b.menu_name_en, b.parent_id, b.order_num, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', b.perms, '#', 'admin', sysdate()
FROM (
    SELECT '服务端平台查询' AS menu_name, 'Server Platform Query' AS menu_name_en,
           @sp_page AS parent_id, 1 AS order_num, 'iov:rsms:serverPlatform:query' AS perms
    UNION ALL SELECT '服务端平台新增', 'Server Platform Add', @sp_page, 2, 'iov:rsms:serverPlatform:add'
    UNION ALL SELECT '服务端平台修改', 'Server Platform Edit', @sp_page, 3, 'iov:rsms:serverPlatform:edit'
    UNION ALL SELECT '服务端平台删除', 'Server Platform Delete', @sp_page, 4, 'iov:rsms:serverPlatform:delete'
    UNION ALL SELECT '服务端平台测试', 'Server Platform Test', @sp_page, 5, 'iov:rsms:serverPlatform:test'
    UNION ALL SELECT '客户端平台查询', 'Client Platform Query', @cp_page, 1, 'iov:rsms:clientPlatform:query'
    UNION ALL SELECT '客户端平台新增', 'Client Platform Add', @cp_page, 2, 'iov:rsms:clientPlatform:add'
    UNION ALL SELECT '客户端平台修改', 'Client Platform Edit', @cp_page, 3, 'iov:rsms:clientPlatform:edit'
    UNION ALL SELECT '客户端平台删除', 'Client Platform Delete', @cp_page, 4, 'iov:rsms:clientPlatform:delete'
    UNION ALL SELECT '客户端平台测试', 'Client Platform Test', @cp_page, 5, 'iov:rsms:clientPlatform:test'
    UNION ALL SELECT '上报车辆查询', 'Reported Vehicle Query', @vehicle_page, 1, 'iov:rsms:vehicle:query'
    UNION ALL SELECT '上报车辆新增', 'Reported Vehicle Add', @vehicle_page, 2, 'iov:rsms:vehicle:add'
    UNION ALL SELECT '上报车辆修改', 'Reported Vehicle Edit', @vehicle_page, 3, 'iov:rsms:vehicle:edit'
    UNION ALL SELECT '上报车辆导出', 'Reported Vehicle Export', @vehicle_page, 4, 'iov:rsms:vehicle:export'
    UNION ALL SELECT '国标消息查询', 'National Standard Message Query', @message_page, 1, 'iov:rsms:message:query'
    UNION ALL SELECT '国标消息补报', 'National Standard Message Resend', @message_page, 2, 'iov:rsms:message:resend'
    UNION ALL SELECT '国标消息导出', 'National Standard Message Export', @message_page, 3, 'iov:rsms:message:export'
    UNION ALL SELECT '国标报警查询', 'National Standard Alarm Query', @alarm_page, 1, 'iov:rsms:alarm:query'
    UNION ALL SELECT '国标报警处理', 'National Standard Alarm Handle', @alarm_page, 2, 'iov:rsms:alarm:handle'
    UNION ALL SELECT '国标报警导出', 'National Standard Alarm Export', @alarm_page, 3, 'iov:rsms:alarm:export'
    UNION ALL SELECT '国标检测报告查询', 'National Standard Report Query', @report_page, 1, 'iov:rsms:report:query'
    UNION ALL SELECT '国标检测报告新增', 'National Standard Report Add', @report_page, 2, 'iov:rsms:report:add'
    UNION ALL SELECT '国标检测报告修改', 'National Standard Report Edit', @report_page, 3, 'iov:rsms:report:edit'
    UNION ALL SELECT '国标检测报告删除', 'National Standard Report Delete', @report_page, 4, 'iov:rsms:report:delete'
    UNION ALL SELECT '国标检测报告导出', 'National Standard Report Export', @report_page, 5, 'iov:rsms:report:export'
) b
WHERE b.parent_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu m WHERE m.perms = b.perms AND m.menu_type = 'F');

UPDATE sys_menu m
JOIN (
    SELECT @sp_page AS parent_id, 1 AS order_num, 'iov:rsms:serverPlatform:query' AS perms
    UNION ALL SELECT @sp_page, 2, 'iov:rsms:serverPlatform:add'
    UNION ALL SELECT @sp_page, 3, 'iov:rsms:serverPlatform:edit'
    UNION ALL SELECT @sp_page, 4, 'iov:rsms:serverPlatform:delete'
    UNION ALL SELECT @sp_page, 5, 'iov:rsms:serverPlatform:test'
    UNION ALL SELECT @cp_page, 1, 'iov:rsms:clientPlatform:query'
    UNION ALL SELECT @cp_page, 2, 'iov:rsms:clientPlatform:add'
    UNION ALL SELECT @cp_page, 3, 'iov:rsms:clientPlatform:edit'
    UNION ALL SELECT @cp_page, 4, 'iov:rsms:clientPlatform:delete'
    UNION ALL SELECT @cp_page, 5, 'iov:rsms:clientPlatform:test'
    UNION ALL SELECT @vehicle_page, 1, 'iov:rsms:vehicle:query'
    UNION ALL SELECT @vehicle_page, 2, 'iov:rsms:vehicle:add'
    UNION ALL SELECT @vehicle_page, 3, 'iov:rsms:vehicle:edit'
    UNION ALL SELECT @vehicle_page, 4, 'iov:rsms:vehicle:export'
    UNION ALL SELECT @message_page, 1, 'iov:rsms:message:query'
    UNION ALL SELECT @message_page, 2, 'iov:rsms:message:resend'
    UNION ALL SELECT @message_page, 3, 'iov:rsms:message:export'
    UNION ALL SELECT @alarm_page, 1, 'iov:rsms:alarm:query'
    UNION ALL SELECT @alarm_page, 2, 'iov:rsms:alarm:handle'
    UNION ALL SELECT @alarm_page, 3, 'iov:rsms:alarm:export'
    UNION ALL SELECT @report_page, 1, 'iov:rsms:report:query'
    UNION ALL SELECT @report_page, 2, 'iov:rsms:report:add'
    UNION ALL SELECT @report_page, 3, 'iov:rsms:report:edit'
    UNION ALL SELECT @report_page, 4, 'iov:rsms:report:delete'
    UNION ALL SELECT @report_page, 5, 'iov:rsms:report:export'
) b ON b.perms = m.perms
SET m.parent_id = b.parent_id,
    m.order_num = b.order_num,
    m.visible = '0',
    m.status = '0'
WHERE b.parent_id IS NOT NULL
  AND m.menu_type = 'F';

-- ------------------------------------------------------------
-- 6. 兜底授权：admin(1)/SuperUser(100) 拥有 车联管理 + 国地标 + 六页面 + 25 按钮
--    INSERT IGNORE 幂等；不扩权 common(2)/其他角色；不回收既有授权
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
  OR (
      m.menu_type = 'F'
      AND m.parent_id IN (@sp_page, @cp_page, @vehicle_page, @message_page, @alarm_page, @report_page)
      AND m.perms IN (
          'iov:rsms:serverPlatform:query', 'iov:rsms:serverPlatform:add',
          'iov:rsms:serverPlatform:edit', 'iov:rsms:serverPlatform:delete',
          'iov:rsms:serverPlatform:test',
          'iov:rsms:clientPlatform:query', 'iov:rsms:clientPlatform:add',
          'iov:rsms:clientPlatform:edit', 'iov:rsms:clientPlatform:delete',
          'iov:rsms:clientPlatform:test',
          'iov:rsms:vehicle:query', 'iov:rsms:vehicle:add',
          'iov:rsms:vehicle:edit', 'iov:rsms:vehicle:export',
          'iov:rsms:message:query', 'iov:rsms:message:resend', 'iov:rsms:message:export',
          'iov:rsms:alarm:query', 'iov:rsms:alarm:handle', 'iov:rsms:alarm:export',
          'iov:rsms:report:query', 'iov:rsms:report:add', 'iov:rsms:report:edit',
          'iov:rsms:report:delete', 'iov:rsms:report:export'
      )
  )
WHERE @rsms_root IS NOT NULL
  AND @iov_root IS NOT NULL
  AND m.menu_id IS NOT NULL;

-- ============================================================
-- 迁移后期望结构（人工核对）：
--   车联管理（M，path=iov）
--     └ 国地标（M，path=rsms）
--         ├ 服务端平台（C，order=1，serverPlatform，iov/rsms/serverPlatform/index，
--         │             iov:rsms:serverPlatform:list = 监管平台配置）
--         │   └ query/add/edit/delete/test（F，1~5）
--         ├ 客户端平台（C，order=2，clientPlatform，iov/rsms/clientPlatform/index，
--         │             iov:rsms:clientPlatform:list = 企业侧客户端实例）
--         │   └ query/add/edit/delete/test（F，1~5）
--         ├ 上报车辆（C，order=3，vehicle，iov/rsms/vehicle/index，
--         │           iov:rsms:vehicle:list）
--         │   └ query/add/edit/export（F，1~4）
--         ├ 国标消息历史（C，order=4，message，iov/rsms/message/index，
--         │               iov:rsms:message:list）
--         │   └ query/resend/export（F，1~3）
--         ├ 国标报警历史（C，order=5，alarm，iov/rsms/alarm/index，
--         │               iov:rsms:alarm:list）
--         │   └ query/handle/export（F，1~3）
--         └ 国标检测报告（C，order=6，report，iov/rsms/report/index，
--                         iov:rsms:report:list）
--             └ query/add/edit/delete/export（F，1~5）
--   节点：1 目录 + 6 页面 + 25 按钮 = 32；权限码 31 条（6 list + 25 按钮）；
--   角色 1/100 兜底 33 节点（含车联管理）；common(2) 不扩权；旧重复节点停用保留。
-- ============================================================
