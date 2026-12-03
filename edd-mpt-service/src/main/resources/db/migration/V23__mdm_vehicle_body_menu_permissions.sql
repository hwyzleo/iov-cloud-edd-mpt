-- ============================================================
-- EDD-MDM：主数据管理 → 产品管理新增「车型车体图管理」页面与权限
-- 依据：MDM-DSN-CR-042（US-138～US-140）、MDM-REQ-CR-042
-- 后端接口：edd-mdm /api/mpt/vehicleBody/v1/assets/**、/packages/**
-- 前端页面：iov-cloud-edd-mpt-ui src/views/mdm/vehicleBody/index.vue
-- 权限点：mdm:product:vehicleBody:asset:list|query|add|edit|remove
--         mdm:product:vehicleBody:package:list|query|publish
-- 幂等：重复执行不会产生重复菜单/权限。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位「产品管理」目录（优先菜单名，回退主数据管理根，再回退 2210）
-- ------------------------------------------------------------
SET @mdm_root = COALESCE(
    (SELECT menu_id FROM sys_menu WHERE menu_name = '主数据管理' AND menu_type = 'M' ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu WHERE menu_id = 2201)
);

SET @mdm_product_dir = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @mdm_root AND menu_name = '产品管理' AND menu_type = 'M' ORDER BY menu_id LIMIT 1),
    (SELECT parent_id FROM sys_menu WHERE component = 'mdm/model/index' ORDER BY menu_id LIMIT 1),
    @mdm_root
);

-- ------------------------------------------------------------
-- 2. 车型车体图管理页面（组件 mdm/vehicleBody/index）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '车型车体图管理', @mdm_product_dir, 8, 'mdmVehicleBody', 'mdm/vehicleBody/index', NULL, '', 1, 0, 'C',
       '0', '0', 'mdm:product:vehicleBody:asset:list', 'picture', 'admin', sysdate()
FROM DUAL
WHERE @mdm_product_dir IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE component = 'mdm/vehicleBody/index');

SET @vb_menu = (SELECT menu_id FROM sys_menu WHERE component = 'mdm/vehicleBody/index' ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮权限（与 MptVehicleBodyAssetController / MptVehicleBodyPackageController 对齐）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '车体图资源查询', @vb_menu, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mdm:product:vehicleBody:asset:list', '#', 'admin', sysdate()
FROM DUAL
WHERE @vb_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mdm:product:vehicleBody:asset:list');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '车体图详情/预览', @vb_menu, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mdm:product:vehicleBody:asset:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @vb_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mdm:product:vehicleBody:asset:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '车体图上传', @vb_menu, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mdm:product:vehicleBody:asset:add', '#', 'admin', sysdate()
FROM DUAL
WHERE @vb_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mdm:product:vehicleBody:asset:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '车体图修改/替换/启停', @vb_menu, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mdm:product:vehicleBody:asset:edit', '#', 'admin', sysdate()
FROM DUAL
WHERE @vb_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mdm:product:vehicleBody:asset:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '车体图删除', @vb_menu, 5, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mdm:product:vehicleBody:asset:remove', '#', 'admin', sysdate()
FROM DUAL
WHERE @vb_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mdm:product:vehicleBody:asset:remove');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '资源包查询', @vb_menu, 6, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mdm:product:vehicleBody:package:list', '#', 'admin', sysdate()
FROM DUAL
WHERE @vb_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mdm:product:vehicleBody:package:list');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '资源包详情', @vb_menu, 7, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mdm:product:vehicleBody:package:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @vb_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mdm:product:vehicleBody:package:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '资源包发布', @vb_menu, 8, '', NULL, NULL, '', 1, 0, 'F', '0', '0',
       'mdm:product:vehicleBody:package:publish', '#', 'admin', sysdate()
FROM DUAL
WHERE @vb_menu IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mdm:product:vehicleBody:package:publish');
