-- ============================================================
-- EDD-MPT：组织管理 → 门店管理 → 门店信息管理 菜单与权限基线
-- （EDD-MPT-REQ/DSN-CR-009，UFR-12-015）
-- ============================================================
-- 背景：
--   组织管理 / 门店管理 / 门店信息管理 页面及按钮权限在部分环境已有存量数据，
--   但缺少统一、幂等的基线迁移；本脚本补齐菜单基线、英文名与角色授权。
-- 本脚本：
--   1) 定位或创建一级目录「组织管理」（M，path=org，order_num=30）；
--   2) 定位或创建二级目录「门店管理」（M，path=dealership，order_num=20）；
--   3) 定位或创建页面「门店信息管理」（C，path=info，
--      component=org/dealership/info/index，perms=org:dealership:info:list）；
--   4) 定位或创建 6 个按钮权限（F）：
--      门店查询 org:dealership:info:query / 门店新增 ...:add /
--      门店修改 ...:edit / 门店删除 ...:remove /
--      门店导出 ...:export / 门店导入 ...:import；
--   5) 仅对 menu_name_en 为空的节点回填英文名（不覆盖既有非空值）；
--   6) 角色 1（admin）/100（SuperUser）兜底授予存在的 9 个节点；
--      已直接拥有页面或任一按钮的角色补齐「门店管理」「组织管理」上级链路。
-- 说明：
--   1) 全部按父级+path/perms 定位，不硬编码 menu_id；缺失才创建，
--      已存在节点保留原 menu_id、名称、组件、路径、perms 与顺序。
--   2) 纯 DML、无 DDL；不修改历史脚本；幂等可重跑。
--   3) Fail-safe：父节点为空跳过下级创建与授权；不回收既有授权，
--      不扩权 common(2) 或其他无关角色。
--   4) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- 节点统计：2 目录 + 1 页面 + 6 按钮 = 9 节点；
--   权限码恰为 org:dealership:info:{list,query,add,edit,remove,export,import} 共 7 条。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位或创建一级目录：组织管理（M，path=org）
-- ------------------------------------------------------------
SET @org_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND path = 'org' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND menu_name = '组织管理' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '组织管理', 'Organization Management', 0, 30, 'org', NULL, NULL, '',
       1, 0, 'M', '0', '0', '', 'building-2', 'admin', sysdate()
FROM DUAL
WHERE @org_root IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = 0 AND path = 'org' AND menu_type = 'M');

SET @org_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND path = 'org' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND menu_name = '组织管理' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 2. 定位或创建二级目录：门店管理（M，path=dealership，父级=组织管理）
-- ------------------------------------------------------------
SET @dealership_root = (SELECT menu_id FROM sys_menu
                        WHERE parent_id = @org_root
                          AND path = 'dealership'
                          AND menu_type = 'M'
                        ORDER BY menu_id LIMIT 1);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '门店管理', 'Store Management', @org_root, 20, 'dealership', NULL, NULL, '',
       1, 0, 'M', '0', '0', '', 'store', 'admin', sysdate()
FROM DUAL
WHERE @org_root IS NOT NULL
  AND @dealership_root IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @org_root AND path = 'dealership' AND menu_type = 'M');

SET @dealership_root = (SELECT menu_id FROM sys_menu
                        WHERE parent_id = @org_root
                          AND path = 'dealership'
                          AND menu_type = 'M'
                        ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 定位或创建页面：门店信息管理（C，父级=门店管理）
-- ------------------------------------------------------------
SET @info_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @dealership_root AND path = 'info' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'org:dealership:info:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '门店信息管理', 'Store Information Management', @dealership_root, 10, 'info',
       'org/dealership/info/index', NULL, '',
       1, 0, 'C', '0', '0', 'org:dealership:info:list', 'store', 'admin', sysdate()
FROM DUAL
WHERE @dealership_root IS NOT NULL
  AND @info_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @dealership_root AND path = 'info' AND menu_type = 'C');

SET @info_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @dealership_root AND path = 'info' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'org:dealership:info:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 4. 定位或创建 6 个按钮权限（F，父级=门店信息管理页面）
-- ------------------------------------------------------------
SET @btn_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'org:dealership:info:query'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '门店查询', 'Dealership Query', @info_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'org:dealership:info:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @info_page IS NOT NULL
  AND @btn_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'org:dealership:info:query');
SET @btn_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'org:dealership:info:query'
                  ORDER BY menu_id LIMIT 1);

SET @btn_add = (SELECT menu_id FROM sys_menu
                WHERE perms = 'org:dealership:info:add'
                ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '门店新增', 'Dealership Add', @info_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'org:dealership:info:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @info_page IS NOT NULL
  AND @btn_add IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'org:dealership:info:add');
SET @btn_add = (SELECT menu_id FROM sys_menu
                WHERE perms = 'org:dealership:info:add'
                ORDER BY menu_id LIMIT 1);

SET @btn_edit = (SELECT menu_id FROM sys_menu
                 WHERE perms = 'org:dealership:info:edit'
                 ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '门店修改', 'Dealership Edit', @info_page, 3, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'org:dealership:info:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @info_page IS NOT NULL
  AND @btn_edit IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'org:dealership:info:edit');
SET @btn_edit = (SELECT menu_id FROM sys_menu
                 WHERE perms = 'org:dealership:info:edit'
                 ORDER BY menu_id LIMIT 1);

SET @btn_remove = (SELECT menu_id FROM sys_menu
                   WHERE perms = 'org:dealership:info:remove'
                   ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '门店删除', 'Dealership Remove', @info_page, 4, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'org:dealership:info:remove', '#', 'admin', sysdate()
FROM DUAL
WHERE @info_page IS NOT NULL
  AND @btn_remove IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'org:dealership:info:remove');
SET @btn_remove = (SELECT menu_id FROM sys_menu
                   WHERE perms = 'org:dealership:info:remove'
                   ORDER BY menu_id LIMIT 1);

SET @btn_export = (SELECT menu_id FROM sys_menu
                   WHERE perms = 'org:dealership:info:export'
                   ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '门店导出', 'Dealership Export', @info_page, 5, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'org:dealership:info:export', '#', 'admin', sysdate()
FROM DUAL
WHERE @info_page IS NOT NULL
  AND @btn_export IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'org:dealership:info:export');
SET @btn_export = (SELECT menu_id FROM sys_menu
                   WHERE perms = 'org:dealership:info:export'
                   ORDER BY menu_id LIMIT 1);

SET @btn_import = (SELECT menu_id FROM sys_menu
                   WHERE perms = 'org:dealership:info:import'
                   ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '门店导入', 'Dealership Import', @info_page, 6, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'org:dealership:info:import', '#', 'admin', sysdate()
FROM DUAL
WHERE @info_page IS NOT NULL
  AND @btn_import IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'org:dealership:info:import');
SET @btn_import = (SELECT menu_id FROM sys_menu
                   WHERE perms = 'org:dealership:info:import'
                   ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 5. 英文名回填：仅空值回填，不覆盖既有非空值，不改其他字段
-- ------------------------------------------------------------
UPDATE sys_menu SET menu_name_en = 'Organization Management'
WHERE menu_id = @org_root AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Store Management'
WHERE menu_id = @dealership_root AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Store Information Management'
WHERE menu_id = @info_page AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Dealership Query'
WHERE menu_id = @btn_query AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Dealership Add'
WHERE menu_id = @btn_add AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Dealership Edit'
WHERE menu_id = @btn_edit AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Dealership Remove'
WHERE menu_id = @btn_remove AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Dealership Export'
WHERE menu_id = @btn_export AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'Dealership Import'
WHERE menu_id = @btn_import AND (menu_name_en IS NULL OR menu_name_en = '');

-- ------------------------------------------------------------
-- 6. 授权（幂等 INSERT IGNORE，不回收、不修改既有授权行）
-- ------------------------------------------------------------
-- 6.1 超级管理员（1）/超级用户（100）兜底：存在的目录、页面与按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.menu_id IN (@org_root, @dealership_root, @info_page,
                         @btn_query, @btn_add, @btn_edit, @btn_remove, @btn_export, @btn_import)
WHERE r.role_id IN (1, 100);

-- 6.2 已直接拥有门店信息管理页面/按钮的角色补齐「门店管理」目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @dealership_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @dealership_root IS NOT NULL
  AND (m.menu_id = @info_page
       OR m.perms IN ('org:dealership:info:list',
                      'org:dealership:info:query',
                      'org:dealership:info:add',
                      'org:dealership:info:edit',
                      'org:dealership:info:remove',
                      'org:dealership:info:export',
                      'org:dealership:info:import'));

-- 6.3 已直接拥有门店信息管理页面/按钮的角色补齐「组织管理」目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @org_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @org_root IS NOT NULL
  AND (m.menu_id = @info_page
       OR m.perms IN ('org:dealership:info:list',
                      'org:dealership:info:query',
                      'org:dealership:info:add',
                      'org:dealership:info:edit',
                      'org:dealership:info:remove',
                      'org:dealership:info:export',
                      'org:dealership:info:import'));

-- ============================================================
-- 迁移后期望的门店信息管理菜单（用于人工核对）
--   组织管理（M，path=org，order_num=30）
--     / 门店管理（M，path=dealership，order_num=20）
--       / 门店信息管理（C，path=info，component=org/dealership/info/index，
--                       perms=org:dealership:info:list，order_num=10）
--         / 门店查询（F，1，org:dealership:info:query）
--         / 门店新增（F，2，org:dealership:info:add）
--         / 门店修改（F，3，org:dealership:info:edit）
--         / 门店删除（F，4，org:dealership:info:remove）
--         / 门店导出（F，5，org:dealership:info:export）
--         / 门店导入（F，6，org:dealership:info:import）
--   节点：2 目录 + 1 页面 + 6 按钮 = 9；权限码 7 条
--   授权：role 1/100 兜底 9 节点；既有页面/按钮角色补齐上级目录；
--         common(2) 与其他无关角色不扩权
-- ============================================================
