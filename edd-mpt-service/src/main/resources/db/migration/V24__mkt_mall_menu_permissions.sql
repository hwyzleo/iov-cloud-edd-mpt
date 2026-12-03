-- EDD-MPT：商城管理菜单与权限（MKT-MALL-DSN-CR-001 §7 / D-005）
-- ============================================================
-- 背景：
--   MKT-MALL 商城子域已交付管理接口 /api/mpt/mall/v1；
--   MPT UI 新增页面 src/views/mall/index.vue（单页五页签：频道/轮播图/专题/商品/订单）。
--   本脚本在「营销管理」目录下新增二级页面「商城管理」，并补齐按钮权限点。
-- 权限点：mkt:mall:query / add / edit
--   页面承载 query；add 覆盖频道/轮播图/专题/商品新增与素材上传；
--   edit 覆盖修改、上下架、订单状态修改与素材上传。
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
-- 2. 二级页面：商城管理（C 类，组件 mall/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '商城管理', @marketing_root, 3, 'mall', 'mall/index', NULL, '', 1, 0, 'C', '0', '0',
       'mkt:mall:query', 'shopping-cart', 'admin', sysdate()
FROM DUAL
WHERE @marketing_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @marketing_root AND path = 'mall');

SET @mall_page = (SELECT menu_id FROM sys_menu
                  WHERE parent_id = @marketing_root AND path = 'mall'
                  ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限点（与后端 @RequiresPermissions 一一对应）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '商城新增', @mall_page, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:mall:add', '#',
       'admin', sysdate()
FROM DUAL WHERE @mall_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:mall:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '商城修改', @mall_page, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'mkt:mall:edit', '#',
       'admin', sysdate()
FROM DUAL WHERE @mall_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:mall:edit');

-- ------------------------------------------------------------
-- 4. 授权
-- 4.1 已拥有营销管理目录的角色自动获得商城管理页面
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @mall_page
FROM sys_role_menu rm
WHERE @mall_page IS NOT NULL
  AND rm.menu_id = @marketing_root;

-- 4.2 页面可见 → 补齐上级目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
WHERE @mall_page IS NOT NULL
  AND rm.menu_id = @mall_page;

-- 4.3 超级管理员（1）/超级用户（100）兜底授权页面与按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
CROSS JOIN sys_menu m
WHERE r.role_id IN (1, 100)
  AND (m.menu_id = @mall_page
       OR m.menu_id = @marketing_root
       OR m.perms LIKE 'mkt:mall:%');

-- 4.4 拥有页面权限的角色获得全部商城按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, m.menu_id
FROM sys_role_menu rm
JOIN sys_menu m ON m.perms LIKE 'mkt:mall:%' AND m.menu_type = 'F'
WHERE @mall_page IS NOT NULL
  AND rm.menu_id = @mall_page;

-- ============================================================
-- 迁移后期望的商城菜单（用于人工核对）
--   目录：营销管理（M，path=marketing）
--   页面：商城管理（C，path=mall，component=mall/index，perms=mkt:mall:query）
--   按钮：mkt:mall:add|edit
--   注意：SGW 需另行配置 /mkt-mall/** 路由（本脚本不含网关配置）。
-- ============================================================
