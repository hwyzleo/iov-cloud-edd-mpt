-- EDD-MPT：社区管理菜单与权限（MKT-COMM-DSN-CR-001 §5.2 / §8）
-- ============================================================
-- 背景：
--   MKT-COMM 社区域已交付运营接口 /api/mpt/comm/v1；
--   MPT UI 新增页面 src/views/comm/index.vue
--   （单页八页签：帖子审核 / 评论审核 / 举报处理 / 内容管理 / 用户管理 / 话题管理 / 敏感词管理 / 数据看板）。
--   本脚本在「营销管理」目录下新增二级页面「社区管理」，并补齐按钮权限点。
-- 权限点（与后端 @RequiresPermissions 一一对应）：
--   mkt:comm:query     页面 + 审核列表/详情/话题列表/处置列表/看板查询
--   mkt:comm:review    帖子与评论审核（含批量审核）
--   mkt:comm:report    举报列表与处理
--   mkt:comm:manage    帖子/评论下架、恢复、强制删除
--   mkt:comm:user      用户禁言/封禁与解除
--   mkt:comm:topic     话题创建/编辑/置顶/封禁
--   mkt:comm:sensitive 敏感词库 CRUD
-- 说明：菜单/权限变更后需重新登录或清理登录缓存，否则前端仍按旧权限集合渲染。
--       全部按 path、component、perms 定位，不依赖固定 menu_id；幂等可重跑。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 一级目录：营销管理（沿用既有；不存在时兜底创建）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '营销管理', 0, 25, 'marketing', NULL, NULL, '', 1, 0, 'M', '0', '0', '', 'shopping', 'admin', sysdate()
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = 0 AND path = 'marketing');

SET @marketing_root = (SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'marketing' LIMIT 1);

-- ------------------------------------------------------------
-- 2. 二级页面：社区管理（C 类，组件 comm/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '社区管理', @marketing_root, 4, 'community', 'comm/index', NULL, '', 1, 0, 'C', '0', '0',
       'mkt:comm:query', 'message', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @marketing_root AND path = 'community');

SET @comm_page = (SELECT menu_id FROM sys_menu
                  WHERE parent_id = @marketing_root AND path = 'community'
                  ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限点（与后端 @RequiresPermissions 一一对应）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '社区审核', @comm_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:comm:review', '#',
       'admin', sysdate()
FROM DUAL WHERE @comm_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:comm:review');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '社区举报处理', @comm_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:comm:report', '#',
       'admin', sysdate()
FROM DUAL WHERE @comm_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:comm:report');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '社区内容管理', @comm_page, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:comm:manage', '#',
       'admin', sysdate()
FROM DUAL WHERE @comm_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:comm:manage');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '社区用户管理', @comm_page, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:comm:user', '#',
       'admin', sysdate()
FROM DUAL WHERE @comm_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:comm:user');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '社区话题管理', @comm_page, 5, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:comm:topic', '#',
       'admin', sysdate()
FROM DUAL WHERE @comm_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:comm:topic');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '社区敏感词管理', @comm_page, 6, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:comm:sensitive', '#',
       'admin', sysdate()
FROM DUAL WHERE @comm_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:comm:sensitive');

-- ------------------------------------------------------------
-- 4. 授权
-- 4.1 已拥有营销管理目录的角色自动获得社区管理页面
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @comm_page
FROM sys_role_menu rm
WHERE @comm_page IS NOT NULL
  AND rm.menu_id = @marketing_root;

-- 4.2 页面可见 → 补齐上级目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
WHERE @comm_page IS NOT NULL
  AND rm.menu_id = @comm_page;

-- 4.3 超级管理员（1）/超级用户（100）兜底授权页面与按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
CROSS JOIN sys_menu m
WHERE r.role_id IN (1, 100)
  AND (m.menu_id = @comm_page
       OR m.menu_id = @marketing_root
       OR m.perms LIKE 'mkt:comm:%');

-- 4.4 拥有页面权限的角色获得全部社区按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, m.menu_id
FROM sys_role_menu rm
JOIN sys_menu m ON m.perms LIKE 'mkt:comm:%' AND m.menu_type = 'F'
WHERE @comm_page IS NOT NULL
  AND rm.menu_id = @comm_page;

-- ============================================================
-- 迁移后期望的社区菜单（用于人工核对）
--   目录：营销管理（M，path=marketing）
--   页面：社区管理（C，path=community，component=comm/index，perms=mkt:comm:query）
--   按钮：mkt:comm:review|report|manage|user|topic|sensitive
--   注意：SGW 需另行配置 /mkt-comm/** 路由（本脚本不含网关配置）。
-- ============================================================
