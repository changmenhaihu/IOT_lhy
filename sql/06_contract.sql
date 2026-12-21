-- 契约冻结阶段：指令查询权限拆分
-- 将 GET /api/commands/{commandId} 从 control:execute 拆出独立的 command:query
-- MySQL 8.0+，可重复执行（INSERT IGNORE 幂等）

USE iot_platform;

-- 1. 新增指令查询权限（第 30 项）
INSERT IGNORE INTO sys_permission (perm_key, perm_name) VALUES
('command:query', '查询指令执行状态');

-- 2. admin 角色重跑全量授权，自动获得新增权限（写法与 03_security.sql 保持一致）
INSERT IGNORE INTO sys_role_permission (role_id, perm_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON r.role_key = 'admin';

-- 3. operator 角色保留指令查询能力：补授 command:query
INSERT IGNORE INTO sys_role_permission (role_id, perm_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.perm_key = 'command:query'
WHERE r.role_key = 'operator';
