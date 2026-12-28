-- ============================================================
-- EDD-MPT：「车联管理 → 能源服务」菜单与权限点（EDD-MPT-REQ/DSN-CR-006）
-- 配套业务服务：IOV-ES（UFR-07-024，权限码 iov:es:* 共 29 条）
-- ============================================================
-- 背景：
--   能源服务（站点管理/枪状态管理/来源管理/操作记录）管理页面在
--   iov-cloud-edd-mpt-ui 落地，页面对应的 MPT 菜单与按钮权限点在本仓库登记。
-- 本脚本：
--   1) 在「车联管理（path=iov）」下新增目录「能源服务」（M，path=es）；
--   2) 新增 4 个页面（C）：
--      站点管理（path=station，component=iov/es/station/index，perms=iov:es:station:list）
--      枪状态管理（path=gun-status，component=iov/es/gunStatus/index，perms=iov:es:gunStatus:list）
--      来源管理（path=source，component=iov/es/source/index，perms=iov:es:source:list）
--      操作记录（path=log，component=iov/es/log/index，perms=iov:es:log:query）
--   3) 新增 25 个按钮权限（F）：
--      站点管理页下：iov:es:station:{query,add,edit,publish,offline,delete}、
--        iov:es:pile:{list,query,add,edit,enable,disable,delete}、
--        iov:es:gun:{list,query,add,edit,enable,disable,delete}、
--        iov:es:price:{query,edit}
--      枪状态管理页下：iov:es:gunStatus:edit
--      来源管理页下：iov:es:source:{add,edit}
--   4) 授权：超级管理员（1）与超级用户（100）兜底授予目录、4 页面与全部 25 按钮；
--      已拥有某页面/按钮的角色补齐其上级目录与页面（不回收、不修改既有授权）。
-- 说明：
--   1) 全部按 path、perms 定位，不依赖固定 menu_id；幂等可重跑。
--   2) 含 menu_name_en（EDD-MPT-DSN-CR-003 多语言），前端按语言回退中文。
--   3) 不修改既有权限码，不回收既有角色授权。
--   4) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- 最终菜单层级：车联管理 / 能源服务 /（站点管理、枪状态管理、来源管理、操作记录）
-- 节点统计：1 目录 + 4 页面 + 25 按钮 = 30 节点；iov:es:* 权限码 29 条。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位「车联管理」目录（按 path=iov 顶层定位，回退菜单名、再回退 2226）
-- ------------------------------------------------------------
SET @iov_root = COALESCE(
    (SELECT menu_id FROM sys_menu WHERE path = 'iov' AND parent_id = 0 ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu WHERE menu_name = '车联管理' AND menu_type = 'M' ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu WHERE menu_id = 2226)
);

-- ------------------------------------------------------------
-- 2. 目录：能源服务（M，path=es，车联管理下级）
-- ------------------------------------------------------------
SET @es_order = (SELECT COALESCE(MAX(order_num), 0) + 1 FROM sys_menu WHERE parent_id = @iov_root);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '能源服务', 'Energy Service', @iov_root, @es_order, 'es', NULL, NULL, '', 1, 0, 'M', '0', '0', '',
       'guide', 'admin', sysdate()
FROM DUAL
WHERE @iov_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @iov_root AND path = 'es');

SET @es_root = (SELECT menu_id FROM sys_menu
                WHERE parent_id = @iov_root AND path = 'es'
                ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 页面（C 类，父级=能源服务目录）
-- ------------------------------------------------------------
-- 3.1 站点管理
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '站点管理', 'Station Management', @es_root, 1, 'station', 'iov/es/station/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:es:station:list', 'monitor', 'admin', sysdate()
FROM DUAL
WHERE @es_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @es_root AND path = 'station');

SET @station_page = (SELECT menu_id FROM sys_menu
                     WHERE parent_id = @es_root AND path = 'station'
                     ORDER BY menu_id LIMIT 1);

-- 3.2 枪状态管理
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '枪状态管理', 'Gun Status Management', @es_root, 2, 'gun-status', 'iov/es/gunStatus/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:es:gunStatus:list', 'time-range', 'admin', sysdate()
FROM DUAL
WHERE @es_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @es_root AND path = 'gun-status');

SET @gun_status_page = (SELECT menu_id FROM sys_menu
                        WHERE parent_id = @es_root AND path = 'gun-status'
                        ORDER BY menu_id LIMIT 1);

-- 3.3 来源管理
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '来源管理', 'Source Management', @es_root, 3, 'source', 'iov/es/source/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:es:source:list', 'tree', 'admin', sysdate()
FROM DUAL
WHERE @es_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @es_root AND path = 'source');

SET @source_page = (SELECT menu_id FROM sys_menu
                    WHERE parent_id = @es_root AND path = 'source'
                    ORDER BY menu_id LIMIT 1);

-- 3.4 操作记录
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '操作记录', 'Operation Log', @es_root, 4, 'log', 'iov/es/log/index', NULL, '',
       1, 0, 'C', '0', '0', 'iov:es:log:query', 'log', 'admin', sysdate()
FROM DUAL
WHERE @es_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @es_root AND path = 'log');

SET @log_page = (SELECT menu_id FROM sys_menu
                 WHERE parent_id = @es_root AND path = 'log'
                 ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 4. 按钮权限（F 类）
-- ------------------------------------------------------------
-- 4.1 站点管理页：站点（6）
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '站点查询', 'Station Query', @station_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:station:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:station:query');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '站点新增', 'Station Add', @station_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:station:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:station:add');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '站点修改', 'Station Edit', @station_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:station:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:station:edit');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '站点上架', 'Station Publish', @station_page, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:station:publish', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:station:publish');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '站点下架', 'Station Offline', @station_page, 5, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:station:offline', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:station:offline');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '站点删除', 'Station Delete', @station_page, 6, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:station:delete', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:station:delete');

-- 4.2 站点管理页：桩（7）
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '桩列表', 'Pile List', @station_page, 7, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:pile:list', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:pile:list');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '桩查询', 'Pile Query', @station_page, 8, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:pile:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:pile:query');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '桩新增', 'Pile Add', @station_page, 9, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:pile:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:pile:add');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '桩修改', 'Pile Edit', @station_page, 10, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:pile:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:pile:edit');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '桩启用', 'Pile Enable', @station_page, 11, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:pile:enable', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:pile:enable');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '桩停用', 'Pile Disable', @station_page, 12, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:pile:disable', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:pile:disable');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '桩删除', 'Pile Delete', @station_page, 13, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:pile:delete', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:pile:delete');

-- 4.3 站点管理页：枪（7）
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '枪列表', 'Gun List', @station_page, 14, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:gun:list', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:gun:list');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '枪查询', 'Gun Query', @station_page, 15, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:gun:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:gun:query');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '枪新增', 'Gun Add', @station_page, 16, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:gun:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:gun:add');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '枪修改', 'Gun Edit', @station_page, 17, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:gun:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:gun:edit');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '枪启用', 'Gun Enable', @station_page, 18, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:gun:enable', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:gun:enable');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '枪停用', 'Gun Disable', @station_page, 19, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:gun:disable', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:gun:disable');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '枪删除', 'Gun Delete', @station_page, 20, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:gun:delete', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:gun:delete');

-- 4.4 站点管理页：价格（2）
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '价格查询', 'Price Query', @station_page, 21, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:price:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:price:query');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '价格修改', 'Price Edit', @station_page, 22, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:price:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @station_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:price:edit');

-- 4.5 枪状态管理页：枪状态设置（1）
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '枪状态设置', 'Gun Status Edit', @gun_status_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:gunStatus:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @gun_status_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:gunStatus:edit');

-- 4.6 来源管理页：来源（2）
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '来源新增', 'Source Add', @source_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:source:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @source_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:source:add');

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '来源修改', 'Source Edit', @source_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'iov:es:source:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @source_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'iov:es:source:edit');

-- ------------------------------------------------------------
-- 5. 授权
-- ------------------------------------------------------------
-- 5.1 超级管理员（1）与超级用户（100）兜底授予目录、4 页面与 25 按钮（共 30 节点）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.menu_id IN (@es_root, @station_page, @gun_status_page, @source_page, @log_page)
        OR m.perms LIKE 'iov:es:%'
WHERE r.role_id IN (1, 100)
  AND @es_root IS NOT NULL;

-- 5.2 已拥有任一 iov:es:* 页面/按钮的角色补齐「能源服务」目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @es_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @es_root IS NOT NULL
  AND (m.menu_id IN (@station_page, @gun_status_page, @source_page, @log_page)
       OR m.perms LIKE 'iov:es:%')
  AND NOT EXISTS (SELECT 1 FROM sys_role_menu x
                  WHERE x.role_id = rm.role_id AND x.menu_id = @es_root);

-- 5.3 已拥有某页面下按钮的角色补齐该页面（按钮必须挂在可见页面下）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, p.menu_id
FROM sys_role_menu rm
INNER JOIN sys_menu child ON child.menu_id = rm.menu_id AND child.menu_type = 'F'
INNER JOIN sys_menu p ON p.menu_id = child.parent_id AND p.menu_type = 'C'
WHERE p.menu_id IN (@station_page, @gun_status_page, @source_page, @log_page)
  AND NOT EXISTS (SELECT 1 FROM sys_role_menu x
                  WHERE x.role_id = rm.role_id AND x.menu_id = p.menu_id);

-- ============================================================
-- 迁移后期望的能源服务菜单（用于人工核对）
--   车联管理（M，path=iov）
--     / 能源服务（M，path=es）
--       / 站点管理（C，path=station，component=iov/es/station/index，
--                   perms=iov:es:station:list）
--         / 站点：query/add/edit/publish/offline/delete（6）
--         / 桩：list/query/add/edit/enable/disable/delete（7）
--         / 枪：list/query/add/edit/enable/disable/delete（7）
--         / 价格：query/edit（2）
--       / 枪状态管理（C，path=gun-status，component=iov/es/gunStatus/index，
--                     perms=iov:es:gunStatus:list）
--         / 枪状态：edit（1）
--       / 来源管理（C，path=source，component=iov/es/source/index，
--                   perms=iov:es:source:list）
--         / 来源：add/edit（2）
--       / 操作记录（C，path=log，component=iov/es/log/index，
--                   perms=iov:es:log:query）
--   节点：1 目录 + 4 页面 + 25 按钮 = 30；权限码 iov:es:* 共 29 条
--   授权：role_id 1 / 100 各 30 条；既有授权不回收、不修改
-- ============================================================
