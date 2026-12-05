-- MP 初始化后或已有数据库升级时执行一次。
-- 如使用定时恢复脚本，升级前将其 sys_job 的 INSERT 改为显式列出旧列：
-- (job_id, name, enabled, job_sort, create_by, update_by, create_time, update_time)
ALTER TABLE `sys_job`
  ADD COLUMN `job_code` varchar(32) DEFAULT NULL COMMENT '岗位编码' AFTER `name`,
  ADD UNIQUE KEY `uniq_job_code` (`job_code`);

-- 仅给 ID 和名称均匹配的内置岗位设置示例编码。
UPDATE `sys_job`
SET `job_code` = CASE `job_id`
  WHEN 8 THEN 'hr'
  WHEN 10 THEN 'product_manager'
  WHEN 11 THEN 'full_stack'
  WHEN 12 THEN 'qa'
END
WHERE `job_code` IS NULL
  AND (`job_id`, `name`) IN (
    (8, '人事专员'),
    (10, '产品经理'),
    (11, '全栈开发'),
    (12, '软件测试')
  );
