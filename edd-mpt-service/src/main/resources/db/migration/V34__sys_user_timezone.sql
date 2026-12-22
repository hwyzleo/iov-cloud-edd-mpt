-- EDD-MPT-DSN-CR-004 门户时区切换：账号时区偏好（可空，未设置时由前端按 账号偏好 > 本地缓存 > 浏览器时区 > 默认 Asia/Shanghai 判定并回写）
ALTER TABLE `sys_user`
    ADD COLUMN `timezone` VARCHAR(64) DEFAULT NULL COMMENT '时区偏好(IANA)' AFTER `lang`;
