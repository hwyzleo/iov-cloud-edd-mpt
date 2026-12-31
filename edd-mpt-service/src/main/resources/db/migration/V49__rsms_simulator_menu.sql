-- ============================================================
-- EDD-MPT：车联管理 → 国地标 → 模拟平台 菜单与权限（Flyway V49）
-- （EDD-MPT-DSN-CR-015，纯 DML 幂等，不修改历史脚本 V46/V47/V48）
-- ============================================================
-- 本脚本：
--   1) 定位「车联管理」根（parent_id=0，path='iov' 或 menu_name='车联管理'）；
--      定位 / 防御性补建「国地标」目录（parent=车联管理根，path='rsms' 或
--      menu_name='国地标'），逻辑与 V48 保持一致；
--   2) 确保「模拟平台」页面（C）位于国地标下：
--      path='simulator'、component='iov/rsms/simulator/index'、
--      perms='iov:rsms:simulator:list'、order_num=7、visible=0、status=0、
--      is_frame=1、is_cache=0、icon='monitor'；
--      按 parent_id=国地标 + menu_type='C' + perms 定位（优先 canonical path
--      与启用态），缺失才补建；已存在则校正 path/component/order/visible/
--      status/is_frame/is_cache，名称/英文名仅在空值时回填，保留既有非空值；
--      同 path 不同 perms 的历史节点不改写、不删除；
--   3) 确保 2 个按钮（F，parent=模拟平台页面）：
--      查看（iov:rsms:simulator:query，order_num=1）、
--      切换策略（iov:rsms:simulator:config，order_num=2）；
--      优先按 parent+perms 定位，兼容父级漂移时按 perms 找回并校正 parent，
--      缺失才补建，已有校正 parent/order/visible/status 并仅回填空名称；
--      不改动其他页面的按钮；
--   4) 角色兜底：仅 role_id 1（admin）/100（SuperUser）授予完整链路
--      （车联管理根 + 国地标目录 + 模拟平台页面 + 2 按钮 = 5 节点），
--      INSERT IGNORE 幂等；不扩权 common(2) 或其他普通角色，不回收任何既有授权；
--      role 1/100 不存在时不产生授权且不报错；
--   5) 全部语句可重复执行（重放无重复节点/授权、无报错），无 DDL、
--      无硬编码 menu_id。
-- 注意：菜单/权限在登录时下发，执行后需重新登录或清理登录缓存。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位车联管理根 / 定位或防御性补建国地标目录（同 V48）
-- ------------------------------------------------------------
SET @iov_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND path = 'iov' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = 0 AND menu_name = '车联管理' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

SET @rsms_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND path = 'rsms' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND menu_name = '国地标' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

SET @rsms_order = (SELECT COALESCE(MAX(order_num), 0) + 1 FROM sys_menu WHERE parent_id = @iov_root);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '国地标', 'National & Local Standards', @iov_root, @rsms_order, 'rsms', NULL, NULL, '',
       1, 0, 'M', '0', '0', '', 'globe', 'admin', sysdate()
FROM DUAL
WHERE @iov_root IS NOT NULL
  AND @rsms_root IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @iov_root AND path = 'rsms' AND menu_type = 'M');

SET @rsms_root = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND path = 'rsms' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @iov_root AND menu_name = '国地标' AND menu_type = 'M'
     ORDER BY menu_id LIMIT 1)
);

UPDATE sys_menu
SET menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '国地标' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'National & Local Standards' ELSE menu_name_en END
WHERE @rsms_root IS NOT NULL
  AND menu_id = @rsms_root;

-- ------------------------------------------------------------
-- 2. 确保国地标下唯一 canonical「模拟平台」页面（C）
--    优先：国地标下 canonical path+perms 且启用态；
--    次选：国地标下 perms 为 canonical（修复 path/component 漂移）
--    仅按 canonical perms 判断存在性，不触碰同 path 不同 perms 的历史节点
-- ------------------------------------------------------------
SET @sim_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'simulator' AND perms = 'iov:rsms:simulator:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:simulator:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '模拟平台', 'Simulator Platform', @rsms_root, 7, 'simulator', 'iov/rsms/simulator/index',
       NULL, '', 1, 0, 'C', '0', '0', 'iov:rsms:simulator:list', 'monitor', 'admin', sysdate()
FROM DUAL
WHERE @rsms_root IS NOT NULL
  AND @sim_page IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE parent_id = @rsms_root AND menu_type = 'C'
                    AND perms = 'iov:rsms:simulator:list');

SET @sim_page = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND path = 'simulator' AND perms = 'iov:rsms:simulator:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @rsms_root AND menu_type = 'C'
       AND perms = 'iov:rsms:simulator:list'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

UPDATE sys_menu
SET component = 'iov/rsms/simulator/index',
    path = 'simulator',
    perms = 'iov:rsms:simulator:list',
    menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '模拟平台' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'Simulator Platform' ELSE menu_name_en END,
    order_num = 7,
    visible = '0',
    status = '0',
    is_frame = 1,
    is_cache = 0,
    icon = CASE WHEN icon IS NULL OR icon = '' OR icon = '#' THEN 'monitor' ELSE icon END
WHERE @rsms_root IS NOT NULL
  AND @sim_page IS NOT NULL
  AND menu_id = @sim_page
  AND menu_type = 'C'
  AND parent_id = @rsms_root;

-- ------------------------------------------------------------
-- 3. 确保 2 个 canonical 按钮（F）挂在模拟平台页面下
--    优先按 parent+perms 定位；父级漂移时按 perms 找回并校正 parent
--    仅回填空名称，保留既有非空自定义名称
-- ------------------------------------------------------------
SET @btn_sim_query = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @sim_page AND menu_type = 'F'
       AND perms = 'iov:rsms:simulator:query'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE menu_type = 'F' AND perms = 'iov:rsms:simulator:query'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '查看', 'Query', @sim_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:simulator:query', '#', 'admin', sysdate()
FROM DUAL
WHERE @sim_page IS NOT NULL
  AND @btn_sim_query IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE menu_type = 'F' AND perms = 'iov:rsms:simulator:query');

SET @btn_sim_query = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @sim_page AND menu_type = 'F'
       AND perms = 'iov:rsms:simulator:query'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE menu_type = 'F' AND perms = 'iov:rsms:simulator:query'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

UPDATE sys_menu
SET parent_id = @sim_page,
    order_num = 1,
    visible = '0',
    status = '0',
    menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '查看' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'Query' ELSE menu_name_en END
WHERE @sim_page IS NOT NULL
  AND @btn_sim_query IS NOT NULL
  AND menu_id = @btn_sim_query
  AND menu_type = 'F'
  AND perms = 'iov:rsms:simulator:query';

SET @btn_sim_config = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @sim_page AND menu_type = 'F'
       AND perms = 'iov:rsms:simulator:config'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE menu_type = 'F' AND perms = 'iov:rsms:simulator:config'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '切换策略', 'Switch Policy', @sim_page, 2, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'iov:rsms:simulator:config', '#', 'admin', sysdate()
FROM DUAL
WHERE @sim_page IS NOT NULL
  AND @btn_sim_config IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu
                  WHERE menu_type = 'F' AND perms = 'iov:rsms:simulator:config');

SET @btn_sim_config = COALESCE(
    (SELECT menu_id FROM sys_menu
     WHERE parent_id = @sim_page AND menu_type = 'F'
       AND perms = 'iov:rsms:simulator:config'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1),
    (SELECT menu_id FROM sys_menu
     WHERE menu_type = 'F' AND perms = 'iov:rsms:simulator:config'
     ORDER BY CASE WHEN visible = '0' AND status = '0' THEN 0 ELSE 1 END, menu_id LIMIT 1)
);

UPDATE sys_menu
SET parent_id = @sim_page,
    order_num = 2,
    visible = '0',
    status = '0',
    menu_name = CASE WHEN menu_name IS NULL OR menu_name = '' THEN '切换策略' ELSE menu_name END,
    menu_name_en = CASE WHEN menu_name_en IS NULL OR menu_name_en = ''
                        THEN 'Switch Policy' ELSE menu_name_en END
WHERE @sim_page IS NOT NULL
  AND @btn_sim_config IS NOT NULL
  AND menu_id = @btn_sim_config
  AND menu_type = 'F'
  AND perms = 'iov:rsms:simulator:config';

-- ------------------------------------------------------------
-- 4. 兜底授权：admin(1)/SuperUser(100) 拥有完整链路
--    （车联管理根 + 国地标目录 + 模拟平台页面 + 2 按钮 = 5 节点）
--    INSERT IGNORE 幂等；仅候选完整上级链路；不扩权 common(2) 或其他角色，
--    不回收既有授权；role 1/100 不存在时无匹配不报错
-- ------------------------------------------------------------
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.menu_id IN (@iov_root, @rsms_root, @sim_page, @btn_sim_query, @btn_sim_config)
WHERE r.role_id IN (1, 100)
  AND @iov_root IS NOT NULL
  AND @rsms_root IS NOT NULL
  AND @sim_page IS NOT NULL
  AND @btn_sim_query IS NOT NULL
  AND @btn_sim_config IS NOT NULL
  AND m.menu_id IS NOT NULL;

-- ============================================================
-- 迁移后期望结构（人工核对）：
--   车联管理（M，path=iov）
--     └ 国地标（M，path=rsms）
--         └ 模拟平台（C，order=7，simulator，iov/rsms/simulator/index，
--                     iov:rsms:simulator:list，visible=0，status=0）
--             ├ 查看（F，order=1，iov:rsms:simulator:query）
--             └ 切换策略（F，order=2，iov:rsms:simulator:config）
--   节点：目录 + 页面 + 2 按钮 = 4（含车联管理根共 5 个授权节点）；
--   角色 1/100 兜底 5 节点；common(2) 与其他普通角色不扩权；
--   同 path 不同 perms 的历史节点保留不动。
-- ============================================================
