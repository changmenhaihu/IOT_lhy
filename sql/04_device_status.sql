-- 设备在线/离线状态、采集健康状态与采集器状态
-- MySQL 8.0+，可重复执行

USE iot_platform;

SET @has_online := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device'
    AND COLUMN_NAME = 'online'
);
SET @ddl := IF(@has_online = 0,
  'ALTER TABLE device ADD COLUMN online TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''是否在线：1 在线，0 离线'' AFTER enabled',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_reachable := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device'
    AND COLUMN_NAME = 'reachable'
);
SET @ddl := IF(@has_reachable = 0,
  'ALTER TABLE device ADD COLUMN reachable TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''Modbus 采集是否可达：1 可达，0 不可达'' AFTER online',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_last_heartbeat_at := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device'
    AND COLUMN_NAME = 'last_heartbeat_at'
);
SET @ddl := IF(@has_last_heartbeat_at = 0,
  'ALTER TABLE device ADD COLUMN last_heartbeat_at DATETIME(3) NULL COMMENT ''最近一次心跳的接收时间'' AFTER reachable',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_last_collect_success_at := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device'
    AND COLUMN_NAME = 'last_collect_success_at'
);
SET @ddl := IF(@has_last_collect_success_at = 0,
  'ALTER TABLE device ADD COLUMN last_collect_success_at DATETIME(3) NULL COMMENT ''最近一次采集成功时间'' AFTER last_heartbeat_at',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_offline_at := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device'
    AND COLUMN_NAME = 'offline_at'
);
SET @ddl := IF(@has_offline_at = 0,
  'ALTER TABLE device ADD COLUMN offline_at DATETIME(3) NULL COMMENT ''最近一次离线时间'' AFTER last_collect_success_at',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_offline_reason := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device'
    AND COLUMN_NAME = 'offline_reason'
);
SET @ddl := IF(@has_offline_reason = 0,
  'ALTER TABLE device ADD COLUMN offline_reason VARCHAR(32) NULL COMMENT ''最近离线原因：HEARTBEAT_TIMEOUT/LWT/SHUTDOWN/COLLECTOR_OFFLINE/DISABLED'' AFTER offline_at',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_collector_id := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device'
    AND COLUMN_NAME = 'collector_id'
);
SET @ddl := IF(@has_collector_id = 0,
  'ALTER TABLE device ADD COLUMN collector_id VARCHAR(64) NULL COMMENT ''最近上报心跳的采集器 ID'' AFTER offline_reason',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_online_heartbeat_index := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device'
    AND INDEX_NAME = 'idx_device_online_heartbeat'
);
SET @ddl := IF(@has_online_heartbeat_index = 0,
  'ALTER TABLE device ADD KEY idx_device_online_heartbeat (online, enabled, last_heartbeat_at)',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_collector_online_index := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device'
    AND INDEX_NAME = 'idx_device_collector_online'
);
SET @ddl := IF(@has_collector_online_index = 0,
  'ALTER TABLE device ADD KEY idx_device_collector_online (collector_id, online)',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS collector_status (
  collector_id VARCHAR(64) NOT NULL COMMENT '采集器 ID',
  status       VARCHAR(16) NOT NULL COMMENT '最近一次状态：ONLINE/OFFLINE',
  reason       VARCHAR(32) NULL COMMENT '状态原因：CONNECTED/LWT/SHUTDOWN',
  status_time  BIGINT      NOT NULL COMMENT '状态时间戳（epoch 毫秒），用于丢弃迟到的 retained 消息',
  updated_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
               ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (collector_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '采集器状态表';
