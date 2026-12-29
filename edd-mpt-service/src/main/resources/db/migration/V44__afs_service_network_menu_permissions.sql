-- ============================================================
-- EDD-MPT：售后服务 → 服务网络管理 菜单与权限
-- （EDD-MPT-REQ/DSN-CR-011，UFR-12-015）
-- ============================================================
-- 背景：
--   售后服务域新增「服务网络管理」页面（服务网络查询/新增/修改、
--   暂停接单/恢复接单），页面对应的 MPT 菜单与按钮权限点在本仓库登记。
-- 本脚本：
--   1) 定位或创建一级目录「售后服务」（M，path=afs，order_num=35）；
--   2) 定位或创建页面「服务网络管理」（C，path=serviceNetwork，
--      component=afs/serviceNetwork/index，perms=afs:serviceNetwork:info:list）；
--   3) 定位或创建 5 个按钮权限（F）：
--      服务网络查询 afs:serviceNetwork:info:query /
--      服务网络新增 ...:add / 服务网络修改 ...:edit /
--      暂停接单 afs:serviceNetwork:accept:pause / 恢复接单 ...:accept:resume；
--   4) 仅对 menu_name_en 为空的节点回填英文名（不覆盖既有非空值）；
--   5) 角色 1（admin）/100（SuperUser）兜底授予存在的 7 个节点；
--      已直接拥有页面或任一按钮的角色补齐页面与「售后服务」目录。
-- 说明：
--   1) 全部按父级+path/perms 定位，不硬编码 menu_id；缺失才创建，
--      已存在节点保留原 menu_id、名称、组件、路径、perms 与顺序。
--   2) 纯 DML、无 DDL；不修改历史脚本；幂等可重跑。
--   3) Fail-safe：父节点为空跳过下级创建与授权；不回收既有授权，
--      不扩权 common(2) 或其他无关角色。
--   4) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- 节点统计：1 目录 + 1 页面 + 5 按钮 = 7 节点；
--   权限码恰为 afs:serviceNetwork:info:{list,query,add,edit} +
--   afs:serviceNetwork:accept:{pause,resume} 共 6 条。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位或创建一级目录：售后服务（M，path=afs）
-- ------------------------------------------------------------
SET @afs_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND path = 'afs' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND menu_name = '售后服务' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '售后服务', 'After-sales Service', 0, 35, 'afs', NULL, NULL, '',
       1, 0, 'M', '0', '0', '', 'wrench', 'admin', sysdate()
FROM DUAL
WHERE @afs_root IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = 0 AND path = 'afs' AND menu_type = 'M');

SET @afs_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND path = 'afs' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND menu_name = '售后服务' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 2. 定位或创建页面：服务网络管理（C，父级=售后服务目录）
-- ------------------------------------------------------------
SET @service_network_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @afs_root AND path = 'serviceNetwork' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'afs:serviceNetwork:info:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务网络管理', 'Service Network Management', @afs_root, 1, 'serviceNetwork',
       'afs/serviceNetwork/index', NULL, '',
       1, 0, 'C', '0', '0', 'afs:serviceNetwork:info:list', 'network', 'admin', sysdate()
FROM DUAL
WHERE @afs_root IS NOT NULL
  AND @service_network_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @afs_root AND path = 'serviceNetwork' AND menu_type = 'C');

SET @service_network_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @afs_root AND path = 'serviceNetwork' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'afs:serviceNetwork:info:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 3. 定位或创建 5 个按钮权限（F，父级=服务网络管理页面）
-- ------------------------------------------------------------
SET @btn_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'afs:serviceNetwork:info:query'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务网络查询', 'Service Network Query', @service_network_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'afs:serviceNetwork:info:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @service_network_page IS NOT NULL
  AND @btn_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'afs:serviceNetwork:info:query');
SET @btn_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'afs:serviceNetwork:info:query'
                  ORDER BY menu_id LIMIT 1);

SET @btn_add = (SELECT menu_id FROM sys_menu
                WHERE perms = 'afs:serviceNetwork:info:add'
                ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务网络新增', 'Service Network Add', @service_network_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'afs:serviceNetwork:info:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @service_network_page IS NOT NULL
  AND @btn_add IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'afs:serviceNetwork:info:add');
SET @btn_add = (SELECT menu_id FROM sys_menu
                WHERE perms = 'afs:serviceNetwork:info:add'
                ORDER BY menu_id LIMIT 1);

SET @btn_edit = (SELECT menu_id FROM sys_menu
                 WHERE perms = 'afs:serviceNetwork:info:edit'
                 ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '服务网络修改', 'Service Network Edit', @service_network_page, 3, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'afs:serviceNetwork:info:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @service_network_page IS NOT NULL
  AND @btn_edit IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'afs:serviceNetwork:info:edit');
SET @btn_edit = (SELECT menu_id FROM sys_menu
                 WHERE perms = 'afs:serviceNetwork:info:edit'
                 ORDER BY menu_id LIMIT 1);

SET @btn_pause = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'afs:serviceNetwork:accept:pause'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '暂停接单', 'Pause Accepting', @service_network_page, 4, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'afs:serviceNetwork:accept:pause', '#', 'admin', sysdate()
FROM DUAL
WHERE @service_network_page IS NOT NULL
  AND @btn_pause IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'afs:serviceNetwork:accept:pause');
SET @btn_pause = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'afs:serviceNetwork:accept:pause'
                  ORDER BY menu_id LIMIT 1);

SET @btn_resume = (SELECT menu_id FROM sys_menu
                   WHERE perms = 'afs:serviceNetwork:accept:resume'
                   ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '恢复接单', 'Resume Accepting', @service_network_page, 5, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'afs:serviceNetwork:accept:resume', '#', 'admin', sysdate()
FROM DUAL
WHERE @service_network_page IS NOT NULL
  AND @btn_resume IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'afs:serviceNetwork:accept:resume');
SET @btn_resume = (SELECT menu_id FROM sys_menu
                   WHERE perms = 'afs:serviceNetwork:accept:resume'
                   ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 4. 英文名回填：仅空值回填，不覆盖既有非空值，不改其他字段
-- ------------------------------------------------------------
UPDATE sys_menu SET menu_name_en = 'After-sales Service'
WHERE menu_id = @afs_root AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Service Network Management'
WHERE menu_id = @service_network_page AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Service Network Query'
WHERE menu_id = @btn_query AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Service Network Add'
WHERE menu_id = @btn_add AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Service Network Edit'
WHERE menu_id = @btn_edit AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Pause Accepting'
WHERE menu_id = @btn_pause AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Resume Accepting'
WHERE menu_id = @btn_resume AND (menu_name_en IS NULL OR menu_name_en = '');

-- ------------------------------------------------------------
-- 5. 授权（幂等 INSERT IGNORE，不回收、不修改既有授权行）
-- ------------------------------------------------------------
-- 5.1 超级管理员（1）/超级用户（100）兜底：存在的目录、页面与 5 个按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.menu_id IN (@afs_root, @service_network_page,
                         @btn_query, @btn_add, @btn_edit, @btn_pause, @btn_resume)
WHERE r.role_id IN (1, 100);

-- 5.2 已直接拥有任一按钮的角色补齐「服务网络管理」页面（按钮必须挂在可见页面下）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @service_network_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @service_network_page IS NOT NULL
  AND (m.menu_id = @service_network_page
       OR m.perms IN ('afs:serviceNetwork:info:list',
                      'afs:serviceNetwork:info:query',
                      'afs:serviceNetwork:info:add',
                      'afs:serviceNetwork:info:edit',
                      'afs:serviceNetwork:accept:pause',
                      'afs:serviceNetwork:accept:resume'));

-- 5.3 已直接拥有服务网络管理页面/按钮的角色补齐「售后服务」目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @afs_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @afs_root IS NOT NULL
  AND (m.menu_id IN (@service_network_page, @btn_query, @btn_add, @btn_edit, @btn_pause, @btn_resume)
       OR m.perms IN ('afs:serviceNetwork:info:list',
                      'afs:serviceNetwork:info:query',
                      'afs:serviceNetwork:info:add',
                      'afs:serviceNetwork:info:edit',
                      'afs:serviceNetwork:accept:pause',
                      'afs:serviceNetwork:accept:resume'));

-- ============================================================
-- 迁移后期望的服务网络管理菜单（用于人工核对）
--   售后服务（M，path=afs，order_num=35）
--     / 服务网络管理（C，path=serviceNetwork，component=afs/serviceNetwork/index，
--                     perms=afs:serviceNetwork:info:list，order_num=1）
--       / 服务网络查询（F，1，afs:serviceNetwork:info:query）
--       / 服务网络新增（F，2，afs:serviceNetwork:info:add）
--       / 服务网络修改（F，3，afs:serviceNetwork:info:edit）
--       / 暂停接单（F，4，afs:serviceNetwork:accept:pause）
--       / 恢复接单（F，5，afs:serviceNetwork:accept:resume）
--   节点：1 目录 + 1 页面 + 5 按钮 = 7；权限码 6 条（info:list + 5 按钮）
--   授权：role 1/100 兜底 7 节点；既有页面/按钮角色补齐页面与售后服务目录；
--         common(2) 与其他无关角色不扩权
-- ============================================================
