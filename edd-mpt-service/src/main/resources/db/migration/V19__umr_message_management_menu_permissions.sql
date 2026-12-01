-- EDD-MPT：消息触达菜单与权限（EDD-UMR-DSN-CR-003 §6）
-- ============================================================
-- 背景：
--   EDD-UMR 已交付 MPT 管理接口：
--     /api/mpt/template/v1/**（umr:template:*）
--     /api/mpt/push-record/v1/page|{id}（umr:push-record:list）
--   MPT UI 新增推送模板、推送记录两个页面，业务请求直连 EDD-UMR。
--   本脚本在「数字底座」目录下新增「消息触达」目录、两个页面及模板按钮权限点。
-- 说明：
--   1) 全部按 path、perms 定位，不依赖固定 menu_id；幂等可重跑。
--   2) 角色 1/100 兜底授予目录、页面与按钮；其他角色由权限管理员显式授权。
--   3) 页面授权必须能补齐上级目录。
--   4) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位「数字底座」目录（按名称定位，回退到服务网关目录的父级、再回退到 2000）
-- ------------------------------------------------------------
SET @base_root = COALESCE(
    (SELECT menu_id FROM sys_menu WHERE menu_name = '数字底座' ORDER BY menu_id LIMIT 1),
    (SELECT parent_id FROM sys_menu WHERE path = 'sgw' ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu WHERE menu_id = 2000)
);

-- ------------------------------------------------------------
-- 2. 目录：消息触达（M，path=umr）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '消息触达', @base_root, 70, 'umr', NULL, NULL, '', 1, 0, 'M', '0', '0', '', 'message',
       'admin', sysdate()
FROM DUAL
WHERE @base_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @base_root AND path = 'umr');

SET @umr_root = (SELECT menu_id FROM sys_menu WHERE parent_id = @base_root AND path = 'umr' LIMIT 1);

-- ------------------------------------------------------------
-- 3. 推送模板页面（C，component=edd/umr/template/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '推送模板', @umr_root, 1, 'template', 'edd/umr/template/index', NULL, '', 1, 0, 'C', '0', '0',
       'umr:template:list', 'form', 'admin', sysdate()
FROM DUAL
WHERE @umr_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @umr_root AND path = 'template');

SET @template_page = (SELECT menu_id FROM sys_menu WHERE parent_id = @umr_root AND path = 'template'
                      ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 4. 推送记录页面（C，component=edd/umr/record/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '推送记录', @umr_root, 2, 'record', 'edd/umr/record/index', NULL, '', 1, 0, 'C', '0', '0',
       'umr:push-record:list', 'log', 'admin', sysdate()
FROM DUAL
WHERE @umr_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @umr_root AND path = 'record');

SET @record_page = (SELECT menu_id FROM sys_menu WHERE parent_id = @umr_root AND path = 'record'
                    ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 5. 推送模板按钮权限点（与 UMR @RequiresPermissions 一一对应）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '模板新增', @template_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:template:add', '#',
       'admin', sysdate()
FROM DUAL WHERE @template_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:template:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '模板修改', @template_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:template:edit', '#',
       'admin', sysdate()
FROM DUAL WHERE @template_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:template:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '模板删除', @template_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:template:remove', '#',
       'admin', sysdate()
FROM DUAL WHERE @template_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:template:remove');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '测试推送', @template_page, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:template:test', '#',
       'admin', sysdate()
FROM DUAL WHERE @template_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:template:test');

-- ------------------------------------------------------------
-- 6. 授权
-- 6.1 超级管理员（1）/超级用户（100）兜底授予目录、页面与按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
CROSS JOIN sys_menu m
WHERE r.role_id IN (1, 100)
  AND (m.menu_id IN (@umr_root, @template_page, @record_page)
       OR m.perms LIKE 'umr:%');

-- ------------------------------------------------------------
-- 6.2 已拥有消息触达下任意菜单/权限点的角色补齐上级目录
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @umr_root
FROM sys_role_menu rm
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @umr_root IS NOT NULL
  AND (m.menu_id IN (@template_page, @record_page)
       OR m.perms LIKE 'umr:%');

-- ============================================================
-- 迁移后期望的消息触达菜单（用于人工核对）
--   数字底座 / 消息触达（M，path=umr）
--     / 推送模板（C，path=template，component=edd/umr/template/index，umr:template:list）
--       / 模板新增|模板修改|模板删除|测试推送（F）
--     / 推送记录（C，path=record，component=edd/umr/record/index，umr:push-record:list）
-- ============================================================
