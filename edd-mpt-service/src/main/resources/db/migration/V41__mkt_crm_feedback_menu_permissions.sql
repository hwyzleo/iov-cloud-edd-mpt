-- ============================================================
-- EDD-MPT：「营销管理 → CRM」新增「意见反馈」菜单与权限
-- （EDD-MPT-REQ-CR-007 / EDD-MPT-DSN-CR-007，UFR-12-010）
-- 配套业务服务：MKT-CRM（MKT-CRM-REQ/DSN-CR-003）
-- ============================================================
-- 背景：
--   MKT-CRM 已交付意见反馈管理接口（列表/详情查询、整理、开始/完成处理），
--   MPT UI 新增页面 src/views/crm/feedback/index.vue；本脚本在菜单权限中心
--   登记页面与处理按钮权限点，权限码与 MKT-CRM @RequiresPermissions、MPT-UI
--   v-hasPermi 三端一致。
-- 本脚本：
--   1) 在「营销管理（path=marketing）→ CRM（path=crm）」下新增 C 类页面
--      「意见反馈」（path=feedback，component=crm/feedback/index，
--      perms=mkt:crm:feedback:query，menu_name_en=Feedback）；
--   2) 新增 F 类按钮「意见反馈处理」（父级=意见反馈页面，
--      perms=mkt:crm:feedback:handle，menu_name_en=Feedback Handle）；
--   3) 角色 1（admin）/100（SuperUser）兜底授予营销管理、CRM 目录、页面与按钮；
--   4) 既有 CRM 权限角色补齐：拥有 mkt:crm:query 的角色获得页面与上级目录，
--      拥有 mkt:crm:manage 的角色获得按钮、页面与上级目录；
--   5) 拥有反馈页面/按钮的角色补齐上级目录（CRM、营销管理）。
-- 说明：
--   1) 父节点锚定营销管理（禁止裸按 path='crm' 定位），全部按 path、perms
--      定位，不硬编码 menu_id；幂等可重跑；父节点缺失时 fail-safe 不插页面。
--   2) 含 menu_name_en（EDD-MPT-DSN-CR-003 多语言），前端按语言回退中文。
--   3) 纯 DML，无 DDL；不新增 F 类 query 按钮（查询权限由页面 C 承载）。
--   4) 不扩权无关角色，不回收、不修改既有权限点与授权行。
--   5) 菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- 最终菜单层级：营销管理 / CRM / 意见反馈（+ 意见反馈处理按钮）；
-- 节点统计：1 页面 + 1 按钮 = 2 节点；权限码 2 条（query / handle）。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 定位父节点：营销管理目录 → CRM 目录（锚定营销管理下）
-- ------------------------------------------------------------
SET @marketing_root = (SELECT menu_id FROM sys_menu
                       WHERE parent_id = 0 AND path = 'marketing'
                       ORDER BY menu_id LIMIT 1);

SET @crm_root = (SELECT menu_id FROM sys_menu
                 WHERE parent_id = @marketing_root
                   AND path = 'crm'
                   AND menu_type = 'M'
                 ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 2. 页面：意见反馈（C 类，父级=CRM 目录，承载查询权限）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '意见反馈', 'Feedback', @crm_root, 4, 'feedback', 'crm/feedback/index', NULL, '',
       1, 0, 'C', '0', '0', 'mkt:crm:feedback:query', 'message', 'admin', sysdate()
FROM DUAL
WHERE @crm_root IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = @crm_root AND path = 'feedback');

SET @feedback_page = (SELECT menu_id FROM sys_menu
                      WHERE parent_id = @crm_root AND path = 'feedback'
                      ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 3. 按钮：意见反馈处理（F 类，父级=意见反馈页面）
-- ------------------------------------------------------------
INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, component, query, route_name,
                      is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT '意见反馈处理', 'Feedback Handle', @feedback_page, 1, '', NULL, NULL, '',
       1, 0, 'F', '0', '0', 'mkt:crm:feedback:handle', '#', 'admin', sysdate()
FROM DUAL
WHERE @feedback_page IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'mkt:crm:feedback:handle');

SET @feedback_handle_btn = (SELECT menu_id FROM sys_menu
                            WHERE perms = 'mkt:crm:feedback:handle' AND menu_type = 'F'
                            ORDER BY menu_id LIMIT 1);

-- ------------------------------------------------------------
-- 4. 授权（幂等 INSERT IGNORE，不回收既有授权）
-- ------------------------------------------------------------
-- 4.1 超级管理员（1）/超级用户（100）兜底：营销管理、CRM 目录、页面与按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
INNER JOIN sys_menu m
        ON m.menu_id IN (@marketing_root, @crm_root, @feedback_page, @feedback_handle_btn)
WHERE r.role_id IN (1, 100)
  AND m.menu_id IS NOT NULL;

-- 4.2 拥有 mkt:crm:query 且菜单正常的角色 → 获得意见反馈页面
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @feedback_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @feedback_page IS NOT NULL
  AND m.perms = 'mkt:crm:query'
  AND m.status = '0';

-- 4.3 拥有 mkt:crm:query 且菜单正常的角色 → 补齐 CRM 与营销管理目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @crm_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @crm_root IS NOT NULL
  AND m.perms = 'mkt:crm:query'
  AND m.status = '0';

INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @marketing_root IS NOT NULL
  AND m.perms = 'mkt:crm:query'
  AND m.status = '0';

-- 4.4 拥有 mkt:crm:manage 且菜单正常的角色 → 获得处理按钮
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @feedback_handle_btn
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @feedback_handle_btn IS NOT NULL
  AND m.perms = 'mkt:crm:manage'
  AND m.status = '0';

-- 4.5 拥有 mkt:crm:manage 且菜单正常的角色 → 获得意见反馈页面（按钮必须挂在可见页面下）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @feedback_page
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @feedback_page IS NOT NULL
  AND m.perms = 'mkt:crm:manage'
  AND m.status = '0';

-- 4.6 拥有 mkt:crm:manage 且菜单正常的角色 → 补齐 CRM 与营销管理目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @crm_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @crm_root IS NOT NULL
  AND m.perms = 'mkt:crm:manage'
  AND m.status = '0';

INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @marketing_root IS NOT NULL
  AND m.perms = 'mkt:crm:manage'
  AND m.status = '0';

-- 4.7 拥有反馈页面/按钮的角色补齐 CRM 目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @crm_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @crm_root IS NOT NULL
  AND (m.menu_id IN (@feedback_page, @feedback_handle_btn)
       OR m.perms LIKE 'mkt:crm:feedback:%');

-- 4.8 拥有 CRM 目录/页面/按钮（含反馈）的角色补齐营销管理目录
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @marketing_root IS NOT NULL
  AND (m.menu_id IN (@marketing_root, @crm_root, @feedback_page, @feedback_handle_btn)
       OR m.perms LIKE 'mkt:crm:%');

-- 4.9 拥有反馈处理按钮的角色补齐页面（按钮必须挂在可见页面下）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @feedback_page
FROM sys_role_menu rm
WHERE @feedback_page IS NOT NULL
  AND @feedback_handle_btn IS NOT NULL
  AND rm.menu_id = @feedback_handle_btn;

-- ============================================================
-- 迁移后期望的 CRM 意见反馈菜单（用于人工核对）
--   一级目录：营销管理（M，path=marketing）
--   二级目录：CRM（M，path=crm）
--   三级页面：意见反馈（C，path=feedback，component=crm/feedback/index，
--                    perms=mkt:crm:feedback:query，menu_name_en=Feedback，order_num=4）
--   按钮：意见反馈处理（F，父级=意见反馈页面，perms=mkt:crm:feedback:handle，
--                       menu_name_en=Feedback Handle，order_num=1）
--   路由：/marketing/crm/feedback
--   节点：1 页面 + 1 按钮 = 2；权限码 mkt:crm:feedback:* 共 2 条
--   授权：role 1/100 各获得营销管理+CRM+页面+按钮；
--         mkt:crm:query 角色获得页面与上级目录；
--         mkt:crm:manage 角色获得按钮、页面与上级目录；无关角色不扩权
-- ============================================================
