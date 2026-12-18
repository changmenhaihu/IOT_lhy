-- 安全模块初始化脚本：账号、角色、权限、操作审计
-- 使用 IF NOT EXISTS / INSERT IGNORE，可重复执行，不会影响已有数据

USE iot_platform;

CREATE TABLE IF NOT EXISTS sys_user (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  username    VARCHAR(50)  NOT NULL COMMENT '登录用户名',
  password    VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',
  nickname    VARCHAR(50)  NULL COMMENT '昵称',
  email       VARCHAR(100) NULL COMMENT '邮箱',
  status      TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1 启用，0 禁用',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_user_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '系统用户表';

CREATE TABLE IF NOT EXISTS sys_role (
  id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  role_name  VARCHAR(50) NOT NULL COMMENT '角色名称',
  role_key   VARCHAR(50) NOT NULL COMMENT '角色标识',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_role_role_key (role_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '系统角色表';

CREATE TABLE IF NOT EXISTS sys_permission (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  perm_key    VARCHAR(100) NOT NULL COMMENT '权限标识，如 device:view',
  perm_name   VARCHAR(100) NOT NULL COMMENT '权限名称',
  status      TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1 启用，0 禁用',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_permission_perm_key (perm_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '系统权限表';

CREATE TABLE IF NOT EXISTS sys_user_role (
  id       BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  user_id  BIGINT NOT NULL COMMENT '用户ID',
  role_id  BIGINT NOT NULL COMMENT '角色ID',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_user_role (user_id, role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '用户-角色关联表';

CREATE TABLE IF NOT EXISTS sys_role_permission (
  id       BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  role_id  BIGINT NOT NULL COMMENT '角色ID',
  perm_id  BIGINT NOT NULL COMMENT '权限ID',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_role_permission (role_id, perm_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '角色-权限关联表';

CREATE TABLE IF NOT EXISTS sys_operate_log (
  id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  log_id           VARCHAR(64)   NOT NULL COMMENT '幂等标识',
  user_id          BIGINT        NULL COMMENT '操作人ID',
  user_name        VARCHAR(50)   NULL COMMENT '操作人用户名',
  module           VARCHAR(50)   NOT NULL COMMENT '业务模块',
  action           VARCHAR(100)  NOT NULL COMMENT '操作描述',
  request_url      VARCHAR(255)  NULL COMMENT '请求地址',
  request_method   VARCHAR(10)   NULL COMMENT '请求方式',
  ip               VARCHAR(64)   NULL COMMENT '客户端IP',
  request_params   TEXT          NULL COMMENT '请求参数',
  response_result  TEXT          NULL COMMENT '响应结果',
  is_success       TINYINT       NOT NULL DEFAULT 1 COMMENT '是否成功：1 成功，0 失败',
  error_msg        VARCHAR(1000) NULL COMMENT '失败原因',
  cost_time        BIGINT        NULL COMMENT '耗时（毫秒）',
  create_time      DATETIME(3)   NOT NULL COMMENT '创建时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_operate_log_log_id (log_id),
  KEY idx_sys_operate_log_create_time (create_time),
  KEY idx_sys_operate_log_user (user_id),
  KEY idx_sys_operate_log_module (module)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '操作审计日志表';

-- 内置角色
INSERT IGNORE INTO sys_role (role_name, role_key) VALUES
('超级管理员', 'admin'),
('操作员', 'operator');

-- 权限标识
INSERT IGNORE INTO sys_permission (perm_key, perm_name) VALUES
('device:view', '查看设备'),
('device:add', '新增设备'),
('device:update', '修改设备'),
('device:delete', '删除设备'),
('point:view', '查看点位'),
('point:add', '新增点位'),
('point:update', '修改点位'),
('point:delete', '删除点位'),
('task:view', '查看采集任务'),
('task:add', '新增采集任务'),
('task:update', '修改采集任务'),
('task:delete', '删除采集任务'),
('data:view', '查看历史数据'),
('control:execute', '下发控制指令'),
('user:view', '查看用户'),
('user:add', '新增用户'),
('user:update', '修改用户'),
('user:delete', '删除用户'),
('user:assignRole', '分配用户角色'),
('role:view', '查看角色'),
('role:add', '新增角色'),
('role:update', '修改角色'),
('role:delete', '删除角色'),
('role:assignPerm', '分配角色权限'),
('perm:view', '查看权限'),
('perm:add', '新增权限'),
('perm:update', '修改权限'),
('perm:delete', '删除权限'),
('log:view', '查看操作审计日志');

-- 初始管理员账号：admin / admin123（仅用于开发与演示，登录后请修改密码）
INSERT IGNORE INTO sys_user (username, password, nickname, status) VALUES
('admin', '$2a$10$SfIfE4hDtrYnxTp3K.diLOYHUMPac/FWLdltZwIA/kUWXlPGJbOCy', '系统管理员', 1);

-- admin 账号绑定 admin 角色
INSERT IGNORE INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
FROM sys_user u
JOIN sys_role r ON r.role_key = 'admin'
WHERE u.username = 'admin';

-- admin 角色拥有全部权限
INSERT IGNORE INTO sys_role_permission (role_id, perm_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON r.role_key = 'admin';

-- operator 角色拥有只读与远程控制权限
INSERT IGNORE INTO sys_role_permission (role_id, perm_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.perm_key IN ('device:view', 'point:view', 'task:view', 'data:view', 'control:execute')
WHERE r.role_key = 'operator';
