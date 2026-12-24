-- ============================================================
-- EDD-MPT：CRM 目录归入「营销管理」（MKT-CRM-DSN-CR-001 菜单层级修正）
-- ============================================================
-- 背景：
--   V36 将 CRM 注册为一级目录；CRM 属于营销域能力，应与内容管理、社区管理、
--   积分管理等一致，统一挂在「营销管理」目录下。
-- 本脚本：
--   1) 将 CRM（M，path=crm）调整为「营销管理」的二级目录（父级=营销管理，排序=6）；
--   2) CRM 下的 3 个页面、按钮权限，其 menu_id、组件、权限标识均不变；
--   3) 已拥有 CRM 或 CRM 页面的角色补齐「营销管理」上级目录授权；
--   4) 不修改 V36 历史迁移，不改变页面与按钮授权范围。
-- 最终菜单层级：营销管理 / CRM / 预约试驾（appointment）、试驾车资源（vehicle）、时段配额（slot）
-- 最终路由：/marketing/crm/appointment、/marketing/crm/vehicle、/marketing/crm/slot
-- 全部按 path、perms 定位，不依赖固定 menu_id；幂等可重跑。
-- 说明：菜单变更后需重新登录或清理登录缓存，前端才会按新菜单树渲染。
-- ============================================================

SET @marketing_root = (SELECT menu_id FROM sys_menu
                       WHERE parent_id = 0 AND path = 'marketing'
                       ORDER BY menu_id LIMIT 1);

SET @crm_root = (SELECT menu_id FROM sys_menu
                 WHERE path = 'crm' AND menu_type = 'M'
                 ORDER BY menu_id LIMIT 1);

-- 1. CRM：一级目录 → 营销管理二级目录
UPDATE sys_menu
SET parent_id   = @marketing_root,
    order_num   = 6,
    update_by   = 'admin',
    update_time = sysdate()
WHERE menu_id = @crm_root
  AND @marketing_root IS NOT NULL;

-- 2. 授权：拥有 CRM 目录/页面/按钮的角色必须同时可见营销管理
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, @marketing_root
FROM sys_role_menu rm
INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE @marketing_root IS NOT NULL
  AND (m.menu_id = @crm_root
       OR m.parent_id = @crm_root
       OR m.perms LIKE 'mkt:crm:%');

-- 超级管理员（1）/超级用户（100）兜底授权营销管理
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, @marketing_root
FROM sys_role r
WHERE r.role_id IN (1, 100)
  AND @marketing_root IS NOT NULL;

-- ============================================================
-- 迁移后期望的 CRM 菜单（用于人工核对）
--   一级目录：营销管理（M，path=marketing）
--   二级目录：CRM（M，path=crm，component=NULL，icon=customer）
--   三级页面：预约试驾（C，path=appointment，component=crm/appointment/index）
--             试驾车资源（C，path=vehicle，component=crm/vehicle/index）
--             时段配额（C，path=slot，component=crm/slot/index）
--   按钮：预约试驾管理（F，perms=mkt:crm:manage，父级=预约试驾页面）
--   路由：/marketing/crm/appointment、/marketing/crm/vehicle、/marketing/crm/slot
-- ============================================================
