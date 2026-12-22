-- 死信持久化：由本地 JSONL 改为 MySQL 表，支撑检索、人工重放与熔断
-- MySQL 8.0+，可重复执行
--
-- 防死信循环的关键约束：
--   1) uk_dead_letter_device_point_event 与 device_data 的幂等键完全一致，
--      同一条数据无论失败多少次都只占一行，重复失败原地 UPDATE，不新增行；
--   2) status 一旦进入 RESOLVED / ABANDONED 即为终态，入库侧的 UPSERT 不改写
--      status 与 replay_count，因此已熔断的死信不会被后续失败"复活"。

USE iot_platform;

CREATE TABLE IF NOT EXISTS device_data_dead_letter (
  id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  device_id        VARCHAR(64)   NOT NULL COMMENT '设备编号',
  point_key        VARCHAR(64)   NOT NULL COMMENT '点位标识',
  metric_value     DOUBLE        NULL COMMENT '采集值（允许为空，便于承载非法值导致的失败）',
  event_time       DATETIME(3)   NOT NULL COMMENT '采集事件时间，与 device_data 幂等键一致',
  received_at      DATETIME(3)   NULL COMMENT '平台接收时间',
  error_type       VARCHAR(32)   NOT NULL COMMENT '失败分类：DATA/UNKNOWN/QUEUE_OVERFLOW',
  error            VARCHAR(1024) NULL COMMENT '最近一次入库失败详情',
  attempts         INT           NOT NULL DEFAULT 0 COMMENT '入库累计尝试次数（取历史最大值）',
  status           VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待重放/RESOLVED 已入库/ABANDONED 已放弃',
  replay_count     INT           NOT NULL DEFAULT 0 COMMENT '人工重放次数，达上限后熔断',
  last_error       VARCHAR(1024) NULL COMMENT '最近一次重放失败详情',
  last_replayed_at DATETIME(3)   NULL COMMENT '最近一次重放时刻',
  resolved_at      DATETIME(3)   NULL COMMENT '重放成功入库时刻',
  created_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次进入死信时刻',
  updated_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最近更新时刻',
  PRIMARY KEY (id),
  UNIQUE KEY uk_dead_letter_device_point_event (device_id, point_key, event_time),
  KEY idx_dead_letter_status_created (status, created_at),
  KEY idx_dead_letter_device (device_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '设备数据入库死信';

-- 死信管理权限：查看与处置分离，处置（重放/放弃）属高危运维操作
INSERT IGNORE INTO sys_permission (perm_key, perm_name) VALUES
('deadletter:view', '查看入库死信'),
('deadletter:replay', '重放与处置入库死信');

-- admin 角色重跑全量授权，自动获得新增权限（写法与 03_security.sql 保持一致）
INSERT IGNORE INTO sys_role_permission (role_id, perm_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON r.role_key = 'admin';