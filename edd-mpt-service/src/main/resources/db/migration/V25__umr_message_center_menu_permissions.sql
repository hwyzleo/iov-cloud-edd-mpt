-- EDD-MPT：消息中心菜单与权限（EDD-UMR-DSN-CR-004 §5.3）
-- ============================================================
-- 背景：
--   EDD-UMR 已交付消息中心 MPT 管理接口：
--     /api/mpt/message-category/v1/**（umr:message-category:*）
--     /api/mpt/message/v1/**（umr:message:*）
--     /api/mpt/message-record/v1/page（umr:message-record:list）
--   MPT UI 新增消息分类、消息管理、发送记录三个页面，业务请求直连 EDD-UMR。
--   本脚本在「数字底座 / 消息触达」目录下新增三个页面与按钮权限点。
-- 说明：
--   1) 全部按 path、perms 定位，不依赖固定 menu_id；幂等可重跑。
--   2) 角色 1/100 兜底授予目录、页面与按钮；已拥有「消息触达」目录的角色自动获得三个页面。
--   3) 页面授权必须能补齐上级目录。
--   4) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位「数字底座」目录与「消息触达」目录（不存在时兜底创建消息触达）
-- ------------------------------------------------------------
SET @base_root = COALESCE(
    (SELECT menu_id FROM sys_menu WHERE menu_name = '数字底座' ORDER BY menu_id LIMIT 1),
    (SELECT parent_id FROM sys_menu WHERE path = 'sgw' ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu WHERE menu_id = 2000)
);

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '消息触达', @base_root, 70, 'umr', NULL, NULL, '', 1, 0, 'M', '0', '0', '', 'message',
       'admin', sysdate()
FROM DUAL
WHERE @base_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @base_root AND path = 'umr');

SET @umr_root = (SELECT menu_id FROM sys_menu WHERE parent_id = @base_root AND path = 'umr' LIMIT 1);

-- ------------------------------------------------------------
-- 2. 消息分类页面（C，component=edd/umr/messageCategory/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '消息分类', @umr_root, 3, 'message-category', 'edd/umr/messageCategory/index', NULL, '', 1, 0, 'C',
       '0', '0', 'umr:message-category:list', 'tree', 'admin', sysdate()
FROM DUAL
WHERE @umr_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @umr_root AND path = 'message-category');

SET @category_page = (SELECT menu_id FROM sys_menu WHERE parent_id = @umr_root
                      AND path = 'message-category' ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 消息管理页面（C，component=edd/umr/message/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '消息管理', @umr_root, 4, 'message', 'edd/umr/message/index', NULL, '', 1, 0, 'C',
       '0', '0', 'umr:message:list', 'email', 'admin', sysdate()
FROM DUAL
WHERE @umr_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @umr_root AND path = 'message');

SET @message_page = (SELECT menu_id FROM sys_menu WHERE parent_id = @umr_root
                     AND path = 'message' ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 4. 发送记录页面（C，component=edd/umr/messageRecord/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '发送记录', @umr_root, 5, 'message-record', 'edd/umr/messageRecord/index', NULL, '', 1, 0, 'C',
       '0', '0', 'umr:message-record:list', 'log', 'admin', sysdate()
FROM DUAL
WHERE @umr_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @umr_root AND path = 'message-record');

SET @record_page = (SELECT menu_id FROM sys_menu WHERE parent_id = @umr_root
                    AND path = 'message-record' ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 5. 消息分类按钮权限点
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '分类新增', @category_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:message-category:add', '#',
       'admin', sysdate()
FROM DUAL WHERE @category_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:message-category:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '分类修改', @category_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:message-category:edit', '#',
       'admin', sysdate()
FROM DUAL WHERE @category_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:message-category:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '分类删除', @category_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:message-category:remove', '#',
       'admin', sysdate()
FROM DUAL WHERE @category_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:message-category:remove');

-- ------------------------------------------------------------
-- 6. 消息管理按钮权限点
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '消息新增', @message_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:message:add', '#',
       'admin', sysdate()
FROM DUAL WHERE @message_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:message:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '消息修改', @message_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:message:edit', '#',
       'admin', sysdate()
FROM DUAL WHERE @message_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:message:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '消息发布撤回', @message_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:message:publish', '#',
       'admin', sysdate()
FROM DUAL WHERE @message_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:message:publish');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '消息删除', @message_page, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'umr:message:remove', '#',
       'admin', sysdate()
FROM DUAL WHERE @message_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'umr:message:remove');

-- ------------------------------------------------------------
-- 7. 授权
-- 7.1 超级管理员（1）/超级用户（100）兜底授予目录、页面与按钮
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
CROSS JOIN sys_menu m
WHERE r.role_id IN (1, 100)
  AND (m.menu_id IN (@umr_root, @category_page, @message_page, @record_page)
       OR m.perms LIKE 'umr:message%');

-- ------------------------------------------------------------
-- 7.2 已拥有「消息触达」目录的角色自动获得三个新页面
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, m.menu_id
FROM sys_role_menu rm
CROSS JOIN sys_menu m
WHERE @umr_root IS NOT NULL
  AND rm.menu_id = @umr_root
  AND m.menu_id IN (@category_page, @message_page, @record_page);

-- ------------------------------------------------------------
-- 7.3 已拥有消息中心任意权限点的角色补齐「消息触达」目录
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @umr_root
FROM sys_role_menu rm
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @umr_root IS NOT NULL
  AND m.perms LIKE 'umr:message%';

-- ============================================================
-- 迁移后期望的消息触达菜单（用于人工核对）
--   数字底座 / 消息触达（M，path=umr）
--     / 推送模板（C）
--     / 推送记录（C）
--     / 消息分类（C，component=edd/umr/messageCategory/index，umr:message-category:list）
--       / 分类新增|分类修改|分类删除（F）
--     / 消息管理（C，component=edd/umr/message/index，umr:message:list）
--       / 消息新增|消息修改|消息发布撤回|消息删除（F）
--     / 发送记录（C，component=edd/umr/messageRecord/index，umr:message-record:list）
-- ============================================================
