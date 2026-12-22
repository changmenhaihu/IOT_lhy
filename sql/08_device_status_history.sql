-- 设备在线状态变更历史：记录 online 状态翻转事件（上线/离线）
-- MySQL 8.0+，可重复执行

USE iot_platform;

CREATE TABLE IF NOT EXISTS device_status_history (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  device_id      VARCHAR(64)  NOT NULL COMMENT '设备编号',
  online         TINYINT(1)   NOT NULL COMMENT '变更后的在线状态：1 上线，0 离线',
  reachable      TINYINT(1)   NULL COMMENT '变更时的 Modbus 可达状态',
  offline_reason VARCHAR(32)  NULL COMMENT '离线原因：HEARTBEAT_TIMEOUT/LWT/SHUTDOWN/COLLECTOR_OFFLINE/DISABLED，上线为 NULL',
  collector_id   VARCHAR(64)  NULL COMMENT '变更时上报的采集器 ID',
  changed_at     DATETIME(3)  NOT NULL COMMENT '状态变更时刻（平台时间）',
  created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '记录入库时间',
  PRIMARY KEY (id),
  KEY idx_device_status_history_device_time (device_id, changed_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '设备在线状态变更历史';
