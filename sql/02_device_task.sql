-- 多设备、多寄存器与采集任务管理
-- MySQL 8.0+，可重复执行

USE iot_platform;

CREATE TABLE IF NOT EXISTS device (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  device_id   VARCHAR(64)  NOT NULL COMMENT '设备编号（业务唯一标识）',
  device_name VARCHAR(128) NOT NULL COMMENT '设备名称',
  protocol    VARCHAR(32)  NOT NULL DEFAULT 'MODBUS_TCP' COMMENT '协议类型',
  host        VARCHAR(128) NOT NULL COMMENT '设备或网关地址',
  port        INT          NOT NULL DEFAULT 502 COMMENT 'Modbus TCP 端口',
  slave_id    INT          NOT NULL DEFAULT 1 COMMENT 'Modbus 从站地址',
  enabled     TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用，0 停用',
  description VARCHAR(255) NULL COMMENT '描述',
  created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
              ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_device_device_id (device_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '设备表';

CREATE TABLE IF NOT EXISTS device_point (
  id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  device_id        VARCHAR(64)   NOT NULL COMMENT '设备编号，对应 device.device_id',
  point_key        VARCHAR(64)   NOT NULL COMMENT '点位标识，设备内唯一，如 value',
  point_name       VARCHAR(128)  NOT NULL COMMENT '点位名称',
  register_address INT           NOT NULL COMMENT '寄存器起始地址（0 基）',
  register_count   INT           NOT NULL DEFAULT 1 COMMENT '占用寄存器数量',
  data_type        VARCHAR(16)   NOT NULL DEFAULT 'UINT16'
                   COMMENT '数据类型：UINT16/INT16/UINT32/INT32/FLOAT32',
  byte_order       VARCHAR(8)    NOT NULL DEFAULT 'ABCD'
                   COMMENT '32 位数据字节/字序：ABCD/CDAB/BADC/DCBA',
  scale_factor     DECIMAL(12,4) NOT NULL DEFAULT 1.0000 COMMENT '缩放系数',
  value_offset     DECIMAL(12,4) NOT NULL DEFAULT 0.0000 COMMENT '偏移量',
  unit             VARCHAR(32)   NULL COMMENT '工程单位',
  writable         TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否可写：1 是，0 否',
  enabled          TINYINT(1)    NOT NULL DEFAULT 1 COMMENT '是否启用',
  created_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                   ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_point_device_key (device_id, point_key),
  KEY idx_point_device_address (device_id, register_address)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '设备点位表';

CREATE TABLE IF NOT EXISTS collection_task (
  id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  task_name        VARCHAR(128) NOT NULL COMMENT '任务名称',
  device_id        VARCHAR(64)  NOT NULL COMMENT '设备编号',
  start_address    INT          NOT NULL COMMENT '批量读取起始地址（0 基）',
  register_count   INT          NOT NULL COMMENT '批量读取寄存器数量',
  poll_interval_ms INT          NOT NULL DEFAULT 5000 COMMENT '采集周期（毫秒）',
  enabled          TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用',
  description      VARCHAR(255) NULL COMMENT '描述',
  created_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                   ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_task_device_name (device_id, task_name),
  KEY idx_task_device_enabled (device_id, enabled),
  KEY idx_task_enabled (enabled)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '采集任务表';

-- device_data 增加点位标识和组合索引，兼容已有数据
SET @has_point_key := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device_data'
    AND COLUMN_NAME = 'point_key'
);
SET @ddl := IF(@has_point_key = 0,
  'ALTER TABLE device_data ADD COLUMN point_key VARCHAR(64) NOT NULL DEFAULT ''value'' COMMENT ''点位标识'' AFTER device_id',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_index := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = 'iot_platform'
    AND TABLE_NAME = 'device_data'
    AND INDEX_NAME = 'idx_device_point_time'
);
SET @ddl := IF(@has_index = 0,
  'ALTER TABLE device_data ADD KEY idx_device_point_time (device_id, point_key, received_at)',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 可选种子数据：与当前 sim-01 模拟器和驱动配置保持一致
INSERT IGNORE INTO device
  (device_id, device_name, protocol, host, port, slave_id, enabled, description)
VALUES
  ('sim-01', 'Modbus 模拟器设备', 'MODBUS_TCP', '127.0.0.1', 1502, 1, 1,
   '本地 oitc/modbus-server 模拟器');

INSERT IGNORE INTO device_point
  (device_id, point_key, point_name, register_address, register_count,
   data_type, byte_order, unit, writable, enabled)
VALUES
  ('sim-01', 'value', '模拟量', 0, 1, 'UINT16', 'ABCD', NULL, 1, 1);

INSERT IGNORE INTO collection_task
  (task_name, device_id, start_address, register_count, poll_interval_ms, enabled)
VALUES
  ('sim-01-holding-0-10', 'sim-01', 0, 10, 1000, 1);
