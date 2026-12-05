-- 工业物联网平台数据库初始化脚本
-- 使用 IF NOT EXISTS，可重复执行，不会影响已有数据

CREATE DATABASE IF NOT EXISTS iot_platform
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE iot_platform;

CREATE TABLE IF NOT EXISTS device_data (
  id           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  device_id    VARCHAR(64) NOT NULL COMMENT '设备编号',
  metric_value DOUBLE      NOT NULL COMMENT '指标值',
  received_at  DATETIME(3) NOT NULL COMMENT '平台接收时间',
  PRIMARY KEY (id),
  KEY idx_device_time (device_id, received_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '设备数据表';
