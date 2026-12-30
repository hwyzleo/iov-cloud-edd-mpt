-- ============================================================
-- EDD-MPT：营销管理 → App运营 → App版本管理 菜单与权限
-- （EDD-MPT-REQ/DSN-CR-013，UFR-12-016）
-- ============================================================
-- 背景：
--   App 版本管理页面（版本列表/确认渠道/发布/停用、更新策略、操作记录）
--   由 MKT-CMS 提供接口，页面对应的 MPT 菜单与按钮权限点在本仓库登记。
-- 本脚本：
--   1) 定位一级目录「营销管理」（M，path=marketing，不新建、不重命名）；
--   2) 定位 / 防御性补建二级目录「App运营」（M，path=app-operation，
--      parent=营销管理，order_num=2，icon=guide，缺失才创建）；
--   3) 定位 / 创建三级页面「App版本管理」（C，parent=App运营，path=appVersion，
--      component=cms/appVersion/index，perms=mkt:cms:appVersion:list，
--      order_num=3，icon=smartphone，menu_name_en=App Version Management）；
--   4) 定位 / 创建 6 个按钮权限（F，parent=页面，order_num=1～6）：
--      版本查询 mkt:cms:appVersion:query / 版本新增 ...:add /
--      版本修改 ...:edit / 版本发布 ...:publish /
--      版本停用 ...:disable / 操作记录 ...:history；
--   5) 仅对 menu_name_en 为空的 App运营/页面/按钮节点回填英文名
--      （不覆盖既有非空值，不修改既有节点其他字段）；
--   6) 角色 1（admin）/100（SuperUser）兜底授予存在的 7 个节点及
--      App运营、营销管理上级链路；不向 common(2) 或其他角色自动扩散授权。
-- 说明：
--   1) 全部按父级+path/perms 定位，不硬编码 menu_id；缺失才创建，
--      已存在节点保留原 menu_id、名称、组件、路径、perms 与顺序。
--   2) 纯 DML、无 DDL；不修改历史脚本（含 V38/V39/V44）；幂等可重跑。
--   3) Fail-safe：营销管理/App运营缺失时跳过下级创建与授权，仅对已存在
--      节点做空值英文回填；不产生孤儿菜单；不回收既有授权；不扩权 common(2)。
--   4) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- 节点统计：1 页面 + 6 按钮 = 7 节点；
--   权限码恰为 mkt:cms:appVersion:{list,query,add,edit,publish,disable,history}
--   共 7 条（页面承载 list + 6 按钮）。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位营销管理目录（既有，不新建、不重命名）
-- ------------------------------------------------------------
SET @marketing_root = (SELECT menu_id FROM sys_menu
                       WHERE parent_id = 0 AND path = 'marketing'
                       ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 2. 定位 / 防御性补建 App运营目录（M 类，营销管理下级）
-- ------------------------------------------------------------
SET @app_operation_root = (SELECT menu_id FROM sys_menu
                           WHERE path = 'app-operation' AND menu_type = 'M'
                           ORDER BY menu_id LIMIT 1);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT 'App运营', 'App Operation', @marketing_root, 2, 'app-operation', NULL, NULL, '',
       1, 0, 'M', '0', '0', '', 'guide', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND @app_operation_root IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE path = 'app-operation' AND menu_type = 'M');

SET @app_operation_root = (SELECT menu_id FROM sys_menu
                           WHERE path = 'app-operation' AND menu_type = 'M'
                           ORDER BY menu_id LIMIT 1);

-- 防御性确保 App运营 位于营销管理下（仅当营销管理存在且父级不一致时）
UPDATE sys_menu
SET parent_id   = @marketing_root,
    update_by   = 'admin',
    update_time = sysdate()
WHERE menu_id = @app_operation_root
  AND @marketing_root IS NOT NULL
  AND @app_operation_root IS NOT NULL
  AND (parent_id IS NULL OR parent_id <> @marketing_root);

-- ------------------------------------------------------------
-- 3. 定位 / 创建页面：App版本管理（C，父级=App运营）
-- ------------------------------------------------------------
SET @app_version_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @app_operation_root AND path = 'appVersion' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'mkt:cms:appVersion:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT 'App版本管理', 'App Version Management', @app_operation_root, 3, 'appVersion',
       'cms/appVersion/index', NULL, '',
       1, 0, 'C', '0', '0', 'mkt:cms:appVersion:list', 'smartphone', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND @app_operation_root IS NOT NULL
  AND @app_version_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @app_operation_root AND path = 'appVersion' AND menu_type = 'C');

SET @app_version_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @app_operation_root AND path = 'appVersion' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE perms = 'mkt:cms:appVersion:list' AND menu_type = 'C'
     ORDER BY menu_id LIMIT 1)
);

-- ------------------------------------------------------------
-- 4. 定位 / 创建 6 个按钮权限（F，父级=App版本管理页面）
-- ------------------------------------------------------------
SET @btn_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'mkt:cms:appVersion:query'
                  ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '版本查询', 'App Version Query', @app_version_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'mkt:cms:appVersion:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND @app_operation_root IS NOT NULL
  AND @app_version_page IS NOT NULL
  AND @btn_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:appVersion:query');
SET @btn_query = (SELECT menu_id FROM sys_menu
                  WHERE perms = 'mkt:cms:appVersion:query'
                  ORDER BY menu_id LIMIT 1);

SET @btn_add = (SELECT menu_id FROM sys_menu
                WHERE perms = 'mkt:cms:appVersion:add'
                ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '版本新增', 'App Version Add', @app_version_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'mkt:cms:appVersion:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND @app_operation_root IS NOT NULL
  AND @app_version_page IS NOT NULL
  AND @btn_add IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:appVersion:add');
SET @btn_add = (SELECT menu_id FROM sys_menu
                WHERE perms = 'mkt:cms:appVersion:add'
                ORDER BY menu_id LIMIT 1);

SET @btn_edit = (SELECT menu_id FROM sys_menu
                 WHERE perms = 'mkt:cms:appVersion:edit'
                 ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '版本修改', 'App Version Edit', @app_version_page, 3, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'mkt:cms:appVersion:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND @app_operation_root IS NOT NULL
  AND @app_version_page IS NOT NULL
  AND @btn_edit IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:appVersion:edit');
SET @btn_edit = (SELECT menu_id FROM sys_menu
                 WHERE perms = 'mkt:cms:appVersion:edit'
                 ORDER BY menu_id LIMIT 1);

SET @btn_publish = (SELECT menu_id FROM sys_menu
                    WHERE perms = 'mkt:cms:appVersion:publish'
                    ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '版本发布', 'App Version Publish', @app_version_page, 4, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'mkt:cms:appVersion:publish', '#', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND @app_operation_root IS NOT NULL
  AND @app_version_page IS NOT NULL
  AND @btn_publish IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:appVersion:publish');
SET @btn_publish = (SELECT menu_id FROM sys_menu
                    WHERE perms = 'mkt:cms:appVersion:publish'
                    ORDER BY menu_id LIMIT 1);

SET @btn_disable = (SELECT menu_id FROM sys_menu
                    WHERE perms = 'mkt:cms:appVersion:disable'
                    ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '版本停用', 'App Version Disable', @app_version_page, 5, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'mkt:cms:appVersion:disable', '#', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND @app_operation_root IS NOT NULL
  AND @app_version_page IS NOT NULL
  AND @btn_disable IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:appVersion:disable');
SET @btn_disable = (SELECT menu_id FROM sys_menu
                    WHERE perms = 'mkt:cms:appVersion:disable'
                    ORDER BY menu_id LIMIT 1);

SET @btn_history = (SELECT menu_id FROM sys_menu
                    WHERE perms = 'mkt:cms:appVersion:history'
                    ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '操作记录', 'App Version Operation History', @app_version_page, 6, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'mkt:cms:appVersion:history', '#', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND @app_operation_root IS NOT NULL
  AND @app_version_page IS NOT NULL
  AND @btn_history IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:cms:appVersion:history');
SET @btn_history = (SELECT menu_id FROM sys_menu
                    WHERE perms = 'mkt:cms:appVersion:history'
                    ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 5. 英文名回填：仅空值回填，不覆盖既有非空值，不改其他字段
-- ------------------------------------------------------------
UPDATE sys_menu SET menu_name_en = 'App Operation'
WHERE menu_id = @app_operation_root AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'App Version Management'
WHERE menu_id = @app_version_page AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'App Version Query'
WHERE menu_id = @btn_query AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'App Version Add'
WHERE menu_id = @btn_add AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'App Version Edit'
WHERE menu_id = @btn_edit AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'App Version Publish'
WHERE menu_id = @btn_publish AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'App Version Disable'
WHERE menu_id = @btn_disable AND (menu_name_en IS NULL OR menu_name_en = '');

UPDATE sys_menu SET menu_name_en = 'App Version Operation History'
WHERE menu_id = @btn_history AND (menu_name_en IS NULL OR menu_name_en = '');

-- ------------------------------------------------------------
-- 6. 授权（幂等 INSERT IGNORE，不回收、不修改既有授权行）
-- ------------------------------------------------------------
-- 6.1 超级管理员（1）/超级用户（100）兜底：7 个节点 + App运营 + 营销管理
--     营销管理/App运营缺失时跳过授权；不向 common(2) 或其他角色自动扩散
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.menu_id IN (@marketing_root, @app_operation_root, @app_version_page,
                         @btn_query, @btn_add, @btn_edit, @btn_publish, @btn_disable, @btn_history)
WHERE r.role_id IN (1, 100)
  AND @marketing_root IS NOT NULL
  AND @app_operation_root IS NOT NULL;

-- ============================================================
-- 迁移后期望的 App版本管理菜单（用于人工核对）
--   营销管理（M，path=marketing）
--     / App运营（M，path=app-operation，order_num=2）
--       / App版本管理（C，path=appVersion，component=cms/appVersion/index，
--                     perms=mkt:cms:appVersion:list，order_num=3，icon=smartphone）
--         / 版本查询（F，1，mkt:cms:appVersion:query）
--         / 版本新增（F，2，mkt:cms:appVersion:add）
--         / 版本修改（F，3，mkt:cms:appVersion:edit）
--         / 版本发布（F，4，mkt:cms:appVersion:publish）
--         / 版本停用（F，5，mkt:cms:appVersion:disable）
--         / 操作记录（F，6，mkt:cms:appVersion:history）
--   节点：1 页面 + 6 按钮 = 7；权限码 7 条（list + 6 按钮）
--   授权：role 1/100 兜底 7 节点 + App运营 + 营销管理 共 9 节点；
--         common(2) 与其他无关角色不扩权
-- ============================================================
