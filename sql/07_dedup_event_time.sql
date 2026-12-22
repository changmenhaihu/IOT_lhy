-- 数据入库幂等：为 device_data 增加事件时间列并加唯一索引
-- 幂等脚本，可重复执行；回填策略保证已有行 event_time 互不相同，
-- 否则唯一索引会因相同 (device_id, point_key, 默认值) 冲突而创建失败。

-- 1) 新增 event_time 列（允许 NULL，先加列再回填）
SET @has_event_time := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device_data'
    AND COLUMN_NAME = 'event_time'
);
SET @ddl := IF(@has_event_time = 0,
  'ALTER TABLE device_data ADD COLUMN event_time DATETIME(3) NULL COMMENT ''采集事件时间（驱动上报，重投时不变）'' AFTER point_key',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2) 回填存量 NULL：用主键 id 派生一个确定且互不相同的时间值。
--    为什么不用 received_at + id 秒：两行 received_at 相差恰好等于 id 之差时
--    仍会碰撞，唯一索引仍可能创建失败。id 本身唯一，以固定起点 + id 秒
--    可保证每行 event_time 严格互异，且不会与当前时间的新数据冲突。
--    仅更新 event_time IS NULL 的行，重复执行不会二次位移。
UPDATE device_data
SET event_time = DATE_ADD('1970-01-01 00:00:00', INTERVAL id SECOND)
WHERE event_time IS NULL;

-- 3) 回填后将列改为 NOT NULL，确保新数据必须带事件时间
SET @is_nullable := (
  SELECT IS_NULLABLE FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device_data'
    AND COLUMN_NAME = 'event_time'
);
SET @ddl := IF(@is_nullable = 'YES',
  'ALTER TABLE device_data MODIFY COLUMN event_time DATETIME(3) NOT NULL COMMENT ''采集事件时间（驱动上报，重投时不变）''',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 4) 新增唯一索引：同一设备 + 测点 + 事件时间只允许一条
SET @has_dedup_key := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device_data'
    AND INDEX_NAME = 'uk_device_point_event'
);
SET @ddl := IF(@has_dedup_key = 0,
  'ALTER TABLE device_data ADD UNIQUE KEY uk_device_point_event (device_id, point_key, event_time)',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
