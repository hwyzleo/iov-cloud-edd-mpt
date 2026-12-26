-- ============================================================
-- EDD-MPT：服务页管理菜单迁移至「营销管理 / App运营」
-- （EDD-MPT-REQ-CR-005 / EDD-MPT-DSN-CR-005 后续修正）
-- ============================================================
-- 背景：
--   V38 将「服务页管理」挂在「营销管理 → 内容管理」下；但按既有 V17/V18 约定，
--   App 页面运营类页面（探索页管理及其同级服务页管理）应统一挂在
--   「营销管理（path=marketing）→ App运营（path=app-operation）」目录下。
--   本脚本将已存在的服务页管理页面移动到 App运营，探索页管理 order_num=1，
--   服务页管理 order_num=2，成为同级页面。
-- 本脚本：
--   1) 按 path / perms 定位「App运营」目录（menu_type='M'，path='app-operation'），
--      已存在则复用（线上已有 App运营，不重复创建）；防御性确保其 parent_id
--      指向营销管理目录；若不存在则在营销管理下补建（营销管理不存在则跳过）；
--   2) 按 perms='mkt:cms:service:query' AND menu_type='C' 定位「服务页管理」页面
--      （兜底 path='service' AND component='cms/service/index'），仅更新
--      parent_id=@app_operation_root、order_num=2，保留其 menu_id、menu_name、
--      component、perms、icon 等字段；不存在则跳过 UPDATE，不报错；
--   3) 不修改服务页下 4 个 F 按钮的 parent_id（仍指向服务页管理 menu_id），
--      不修改探索页管理（order_num=1）及其权限；
--   4) 为已拥有服务页管理页面或拥有 mkt:cms:service:% 权限的角色补齐
--      App运营目录授权（INSERT IGNORE）；超级管理员（1）与超级用户（100）兜底
--      补齐 App运营目录授权；不回收任何既有授权（保留内容管理/营销管理等授权）；
--   5) 不修改 V38 或其他历史迁移脚本。
-- 幂等性：全部按 path / perms 定位，不依赖固定 menu_id；可重复执行，不产生
--   重复目录、页面或角色授权记录。
-- 最终菜单层级：营销管理 → App运营 → 服务页管理
-- 最终路由：/marketing/app-operation/service
-- 说明：菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位营销管理目录
-- ------------------------------------------------------------
SET @marketing_root = (SELECT menu_id FROM sys_menu
                       WHERE parent_id = 0 AND path = 'marketing'
                       ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 2. 定位/防御性补建 App运营目录（M 类，营销管理下级）
-- ------------------------------------------------------------
SET @app_operation_root = (SELECT menu_id FROM sys_menu
                           WHERE path = 'app-operation' AND menu_type = 'M'
                           ORDER BY menu_id LIMIT 1);

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT 'App运营', @marketing_root, 2, 'app-operation', NULL, NULL, '', 1, 0, 'M', '0', '0', '', 'guide',
       'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE path = 'app-operation' AND menu_type = 'M');

SET @app_operation_root = (SELECT menu_id FROM sys_menu
                           WHERE path = 'app-operation' AND menu_type = 'M'
                           ORDER BY menu_id LIMIT 1);

-- 防御性确保 App运营 位于营销管理下（V18 已处理，重跑/异常链下补齐）
UPDATE sys_menu
SET parent_id   = @marketing_root,
    update_by   = 'admin',
    update_time = sysdate()
WHERE menu_id = @app_operation_root
  AND @marketing_root IS NOT NULL
  AND (parent_id IS NULL OR parent_id <> @marketing_root);

-- ------------------------------------------------------------
-- 3. 定位服务页管理页面（优先按页面查询权限，兜底按 path+component）
-- ------------------------------------------------------------
SET @service_page = (SELECT menu_id FROM sys_menu
                     WHERE perms = 'mkt:cms:service:query' AND menu_type = 'C'
                     ORDER BY menu_id LIMIT 1);

SET @service_page = COALESCE(@service_page,
                     (SELECT menu_id FROM sys_menu
                      WHERE path = 'service' AND component = 'cms/service/index' AND menu_type = 'C'
                      ORDER BY menu_id LIMIT 1));

-- 4. 服务页管理：内容管理 → App运营（同级于探索页管理，order_num=2）
--    保留 menu_id、menu_name、component、perms、icon 等；不动其下 F 按钮 parent_id
UPDATE sys_menu
SET parent_id   = @app_operation_root,
    order_num   = 2,
    update_by   = 'admin',
    update_time = sysdate()
WHERE menu_id = @service_page
  AND @app_operation_root IS NOT NULL;

-- ------------------------------------------------------------
-- 5. 授权：仅补齐 App运营目录，不回收既有授权
-- ------------------------------------------------------------
-- 5.1 已拥有服务页管理页面或 mkt:cms:service:% 权限的角色补齐 App运营目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @app_operation_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @app_operation_root IS NOT NULL
  AND (m.menu_id = @service_page OR m.perms LIKE 'mkt:cms:service:%');

-- 5.2 超级管理员（1）与超级用户（100）兜底补齐 App运营目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, @app_operation_root
FROM sys_role r
WHERE r.role_id IN (1, 100)
  AND @app_operation_root IS NOT NULL;

-- ============================================================
-- 迁移后期望状态（用于人工核对）
--   一级目录：营销管理（M，path=marketing）
--   二级目录：App运营（M，path=app-operation，parent_id=营销管理，order_num=2）
--   三级页面：探索页管理（C，path=explore，parent_id=App运营，order_num=1）
--   三级页面：服务页管理（C，path=service，component=cms/service/index，
--             perms=mkt:cms:service:query，parent_id=App运营，order_num=2）
--   按钮：mkt:cms:service:add|edit|publish|offline（F，父级=服务页管理 menu_id，不变）
--   内容管理目录下不再存在 path='service' 的页面
--   路由：/marketing/app-operation/service
--   授权：拥有服务页页面/权限的角色与 1/100 均具备 App运营目录授权，
--         既有内容管理/营销管理/探索页/服务页授权均不被回收
-- ============================================================
