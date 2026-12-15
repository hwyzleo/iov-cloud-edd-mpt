-- EDD-MPT-DSN-CR-003 门户多语言：账号语言偏好 + 菜单/字典英文翻译列
ALTER TABLE `sys_user`
    ADD COLUMN `lang` VARCHAR(10) NOT NULL DEFAULT 'zh-CN' COMMENT '语言偏好(BCP 47)' AFTER `pwd_reset_required`;

ALTER TABLE `sys_menu`
    ADD COLUMN `menu_name_en` VARCHAR(50) DEFAULT NULL COMMENT '菜单英文名' AFTER `menu_name`;

ALTER TABLE `sys_dict_data`
    ADD COLUMN `dict_label_en` VARCHAR(100) DEFAULT NULL COMMENT '字典标签英文' AFTER `dict_label`;

-- 存量平台菜单英文名回填（幂等；不存在则跳过，未覆盖的菜单缺省回退中文）
UPDATE `sys_menu` SET `menu_name_en` = 'System Management' WHERE `menu_name` = '系统管理' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'System Monitoring' WHERE `menu_name` = '系统监控' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'System Tools' WHERE `menu_name` = '系统工具' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'User Management' WHERE `menu_name` = '用户管理' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Role Management' WHERE `menu_name` = '角色管理' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Menu Management' WHERE `menu_name` = '菜单管理' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Department Management' WHERE `menu_name` = '部门管理' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Position Management' WHERE `menu_name` = '岗位管理' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Dictionary Management' WHERE `menu_name` = '字典管理' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Dictionary Data' WHERE `menu_name` = '字典数据' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Parameter Settings' WHERE `menu_name` = '参数设置' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Notifications' WHERE `menu_name` = '通知公告' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Log Management' WHERE `menu_name` = '日志管理' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Operation Logs' WHERE `menu_name` = '操作日志' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Login Logs' WHERE `menu_name` = '登录日志' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Online Users' WHERE `menu_name` = '在线用户' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Scheduled Jobs' WHERE `menu_name` = '定时任务' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Code Generation' WHERE `menu_name` = '代码生成' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Form Builder' WHERE `menu_name` = '表单构建' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Profile' WHERE `menu_name` = '个人中心' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Service Gateway' WHERE `menu_name` = '服务网关' AND `menu_name_en` IS NULL;
UPDATE `sys_menu` SET `menu_name_en` = 'Object Storage' WHERE `menu_name` = '对象存储' AND `menu_name_en` IS NULL;

-- 常用平台字典英文标签回填（幂等；不存在则跳过）
UPDATE `sys_dict_data` SET `dict_label_en` = 'Normal' WHERE `dict_label` = '正常' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Disabled' WHERE `dict_label` = '停用' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Male' WHERE `dict_label` = '男' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Female' WHERE `dict_label` = '女' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Unknown' WHERE `dict_label` = '未知' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Yes' WHERE `dict_label` = '是' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'No' WHERE `dict_label` = '否' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Show' WHERE `dict_label` = '显示' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Hide' WHERE `dict_label` = '隐藏' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Success' WHERE `dict_label` = '成功' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Failed' WHERE `dict_label` = '失败' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Directory' WHERE `dict_label` = '目录' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Menu' WHERE `dict_label` = '菜单' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Button' WHERE `dict_label` = '按钮' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Notice' WHERE `dict_label` = '通知' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Announcement' WHERE `dict_label` = '公告' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Draft' WHERE `dict_label` = '草稿' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Published' WHERE `dict_label` = '已发布' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Offline' WHERE `dict_label` = '已下线' AND `dict_label_en` IS NULL;
UPDATE `sys_dict_data` SET `dict_label_en` = 'Unpublished' WHERE `dict_label` = '未发布' AND `dict_label_en` IS NULL;
