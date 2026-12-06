-- eladmin-mp 存量库：修正仍处于暂停状态且保留默认配置的任务告警示例。
-- testTask.run 已在 QuartzTasksConfig 注册，任务继续保持暂停。

UPDATE `sys_quartz_job`
SET `bean_name` = 'testTask'
WHERE `job_id` = 5
  AND `job_name` = '任务告警测试'
  AND BINARY `bean_name` = 'Test'
  AND `method_name` = 'run'
  AND `params` IS NULL
  AND `is_pause` = b'1';
