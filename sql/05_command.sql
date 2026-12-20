-- 控制指令生命周期：指令记录、ACK 回执、重试与超时
-- MySQL 8.0+，可重复执行

USE iot_platform;

CREATE TABLE IF NOT EXISTS device_command (
  id            BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
  command_id    VARCHAR(36)    NOT NULL COMMENT '指令唯一标识（UUID）',
  device_id     VARCHAR(64)    NOT NULL COMMENT '目标设备编号',
  point_key     VARCHAR(64)    NOT NULL COMMENT '目标点位标识',
  command_value DECIMAL(30,10) NOT NULL COMMENT '下发控制值',
  status        VARCHAR(16)    NOT NULL COMMENT '状态：SENT/SUCCESS/FAILED/TIMEOUT',
  attempt       INT            NOT NULL DEFAULT 1 COMMENT '当前已尝试次数',
  max_attempts  INT            NOT NULL DEFAULT 3 COMMENT '最大尝试次数',
  next_retry_at DATETIME(3)    NULL COMMENT '下次重试时间，终态为空',
  expires_at    DATETIME(3)    NOT NULL COMMENT '指令过期时间，驱动过期后拒绝执行',
  last_sent_at  DATETIME(3)    NULL COMMENT '最近一次发布 MQTT 的平台时间',
  acked_at      DATETIME(3)    NULL COMMENT '收到终态 ACK 的平台时间',
  timeout_at    DATETIME(3)    NULL COMMENT '判定超时的平台时间',
  late_ack      TINYINT(1)     NOT NULL DEFAULT 0 COMMENT '是否超时后才收到 ACK：1 是，0 否',
  error_code    VARCHAR(64)    NULL COMMENT '失败错误码',
  error_message VARCHAR(255)   NULL COMMENT '失败错误信息',
  created_at    DATETIME(3)    NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at    DATETIME(3)    NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_device_command_command_id (command_id),
  KEY idx_device_command_retry (status, next_retry_at),
  KEY idx_device_command_device_created (device_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '设备控制指令表';
