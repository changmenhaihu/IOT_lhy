# 迁移交接文档 v1

> 生成/保存时间：2026-12-16  
> 最新状态更新（2026-12-23，平台治理与实时看板阶段）：文档已按最新代码与实测结果同步。当前 HEAD 为 `c8bf315`（提交说明“新增实时看板 WebSocket 后端推送，含订阅过滤、双鉴权、背压保护与容器超时/停机清理”，31 files +2743/-4），自上次文档更新（`beb8b64`，当时 HEAD `8dcee35`）以来依次完成 8 个代码提交：`5d59e68`（契约冻结：统一响应/全列表分页/OpenAPI/指令查询权限拆分）、`3812d4c`（数据面 value 校验与 MQTT 首次连接重试）、`9500902`（eventTime 幂等去重）、`cd7349c`（DeadLetterStore 接口抽象）、`b622f25`（设备状态历史与指令控制面）、`bc0093c`（状态翻转原子化与测试时区修复）、`b5fa2b3`（死信重放与管理接口、死信 MySQL 化）、`c8bf315`（实时看板 WebSocket 后端）。本地全量测试 **208/208**（iot-platform 168、modbus-driver 40）；GitHub Actions 最新 run `51257098561`（`c8bf315`）success（platform 1m38s、driver 51s）；期间 `5d59e68` 的 run `50731418062` 因 EMQX 启动竞态失败（由 `3812d4c` 首次连接重试修复）、`b622f25` 的 run `50994532424` 因 UTC 时区与先查后改竞态失败（由 `bc0093c` 修复），其余代码提交 CI 均绿。本地 `main` 与 `origin/main` 同步（`0 0`）、工作区干净。本次文档状态更新单独提交并推送（完整 SHA 以 `git log -1` 为准）。**提交信息约定已变更：不再加 `feat:`/`fix:` 等 Conventional 前缀，用中文动词开头（自 `b5fa2b3` 起）**；`5d59e68`–`b622f25`/`bc0093c` 仍带历史前缀，保留原样。
> 历史状态更新（2026-12-21，控制指令生命周期阶段）：文档已按最新代码与实测结果同步。当时 HEAD 为 `8dcee3591489a7a858aa099e8c1d17d999d2dc22`（短 SHA `8dcee35`，提交说明“新增控制指令生命周期：设备 ACK、超时重试与执行状态查询”），此前依次为 `54cf1af`（时区修复）、`2c3c04b`（设备在线状态）、`27dafad`（安全模块）、`bc95e51`（升级 Java 21）、`f6baf1d`（CI 忽略纯 Markdown）；本地全量测试 94/94（iot-platform 60、modbus-driver 34），UTC 时区专项 `DeviceCommandIntegrationTest` 6/6；GitHub Actions 当时最新 run `50611480374`（`8dcee35`）已通过，耗时约 1m29s；本地 `main` 与 `origin/main` 同步、工作区干净。该次文档状态更新提交为 `beb8b64`。
> 历史状态更新（2026-12-17，CI 阶段）：已新增 GitHub Actions CI，提交为 `fe3f0f399b94d4d4e371055751cd21c776037671`（短 SHA `fe3f0f3`，提交说明“新增 GitHub Actions CI”），包含 `.github/workflows/ci.yml` 与 `README.md`；本地按 CI 同命令 `mvn -B -ntp test` 验证两模块 35+13=48 通过（见 6.2.3）；推送后 GitHub Actions 首轮运行（run `50011812148`）已通过。第一次文档状态更新提交 `f54bacd`（已推送 `09a2153..f54bacd`），随后第二次文档补充记录 CI 首跑结果。
> 历史状态更新（2026-12-17，Testcontainers 阶段）：Testcontainers 测试基础设施已提交为 `a00348110375c0ddcd23b21d6e46a1b60792e999`（短 SHA `a003481`，提交说明“新增 Testcontainers 测试基础设施”）；当时两个模块全量 48/48（见 6.2.3）。文档状态更新提交为 `09a2153`（`更新迁移交接文档至最新状态`）。
> 历史状态更新（2026-12-16 15:32）：交接文档 `MIGRATION_HANDOFF_v1.md` 已按用户要求提交为 `d282b79691087160d1c1d926f52e03b7c1219570`（短 SHA `d282b79`，提交说明“新增迁移交接文档”）并推送到 `origin/main`；随后执行两个模块全量 `mvn -B test`，46 个测试全部通过（见 6.2.4）。
> 历史状态更新（2026-12-16 15:31）：入库质量检查代码已由用户审阅，提交为 `02fc348043d536e1b01fe37b8789fd16e3eadbb6`（短 SHA `02fc348`，提交说明“新增入库质量检查”）并推送到 `origin/main`。  
> 标注约定：【代码事实】来自仓库/运行环境；【对话意图】来自此前对话或经预览确认的方案；【不确定】无法由现有证据确认；【缺失】当前没有保留原文或文件。

## 0. 项目/任务一句话

【代码事实】这是一个 **Java 21** + Spring Boot 3.3.5 的工业物联网实践项目 `IOT_lhy`：`modbus-driver` 通过 Modbus TCP 采集设备数据并发布到 EMQX MQTT（报文携带驱动时钟 `eventTime`），同时上报心跳、采集器状态与指令 ACK；`iot-platform` 订阅数据/心跳/采集器状态/指令 ACK 四类主题，执行入库质量校验（含 value 非空/有限数）、`eventTime` 幂等批量入库、设备在线状态维护与翻转历史、控制指令生命周期管理（列表/取消/人工重试/离线策略）、死信 MySQL 存储与人工重放治理，并提供设备/点位/任务管理、历史查询、远程控制、安全认证、RBAC（32 项权限）、操作审计、OpenAPI 3 文档与统一响应/分页契约；`c8bf315` 起新增 `/ws/dashboard` 实时看板 WebSocket 后端推送（实时数据/设备状态/指令状态三类消息，订阅过滤、query token 与首帧 auth 双鉴权、背压保护，**不含任何前端**）。当前最新代码阶段为实时看板 WebSocket 后端（`c8bf315`）：本地 208/208 测试通过，GitHub Actions 最新 run `51257098561` 通过。此前平台治理各阶段（契约冻结 `5d59e68`、数据面校验与 MQTT 重试 `3812d4c`、eventTime 幂等 `9500902`、DeadLetterStore 抽象 `cd7349c`、控制面收敛 `b622f25` + 原子化修复 `bc0093c`、死信重放与 MySQL 化 `b5fa2b3`）与控制指令生命周期（`8dcee35`）、安全模块（`27dafad`）、设备在线状态（`2c3c04b` + `54cf1af`）、Java 21（`bc95e51`）、CI（`fe3f0f3`/`f6baf1d`，`b622f25` 升级 actions v5）、Testcontainers（`a003481`）、入库质量（`02fc348`）均已完成并推送。下一阶段候选为 README roadmap 剩余项（看板前端 ECharts 与阈值告警、JWT 无状态鉴权、完整业务集成测试）与看板增强项（概览统计广播、REST 首屏快照、最新值合并/优先级节流），等待用户确认。

## 1. 目标与范围

### 1.1 项目整体目标
- 【对话意图】作为求职/实习作品持续完善，覆盖 `Modbus 采集 → MQTT → 批量入库 → 历史查询 → 远程控制` 完整链路；README 定位为个人学习与实践项目。
- 【代码事实】仓库已包含：
  - 配置外部化与默认值保持；
  - 入库失败分级处理：连接类故障整批回队指数退避，数据类故障逐条降级，重试上限后写本地 JSONL 死信；
  - 有界内存队列与溢出淘汰；
  - 平台与驱动侧优雅关闭；
  - 多设备、多点位、多采集任务管理 API 与配置快照；
  - 点位级控制路由，支持 `UINT16 / INT16 / UINT32 / INT32 / FLOAT32`；
  - 平台侧控制值范围校验与任务覆盖校验（已提交于 `ebc09ea`）；
  - 入库质量检查（已提交于 `02fc348`）；
  - Testcontainers 自包含测试基础设施（已提交于 `a003481`）；
  - GitHub Actions CI 工作流（已提交于 `fe3f0f3`，后由 `f6baf1d` 忽略纯 Markdown、`bc95e51` 升至 Java 21）；
  - Java 21 升级（已提交于 `bc95e51`）；
  - 接口安全、RBAC 与操作审计（已提交于 `27dafad`）；
  - 设备在线/离线状态检测（已提交于 `2c3c04b`，时区修复 `54cf1af`）；
  - 控制指令生命周期：设备 ACK、超时重试、迟到 ACK 与执行状态查询（已提交于 `8dcee35`）；
  - API 契约冻结：统一成功响应 `ApiResponse`、全列表分页 `PageResult`、OpenAPI 3/Swagger UI、`command:query` 权限拆分（已提交于 `5d59e68`）；
  - 数据面收敛：value 非空/有限数校验、驱动 MQTT 首次连接重试（`3812d4c`）、`eventTime` 幂等去重（`9500902`）、`DeadLetterStore` 接口抽象（`cd7349c`）；
  - 控制面收敛：设备状态翻转历史、指令分页列表/取消/人工重试、离线策略 lenient/strict、队列丢弃监控（`b622f25`），状态翻转行锁原子化与测试时区修复（`bc0093c`）；
  - 死信治理：MySQL 死信表 + JSONL 降级、分页检索、人工单条/批量重放与放弃、重放次数熔断防循环（已提交于 `b5fa2b3`）；
  - 实时看板 WebSocket 后端推送：`/ws/dashboard` 三类消息、订阅过滤、双鉴权、背压保护、容器超时与停机清理（已提交于 `c8bf315`，仅后端无前端）。

### 1.2 历史阶段范围（入库质量检查，已通过预览确认并已实现）
【对话意图】用户先说“先给入库质量检查的预览”，随后回复“按此实现”，批准的范围包括：
- 在消息入队前校验：
  - JSON 合法；
  - 报文 `payload.deviceId` 非空；
  - 报文 `deviceId` 与主题 `device/{deviceId}/data` 中提取的 `topicDeviceId` 一致；
  - 设备存在且在 `device.enabled` 中启用；
  - 点位存在于该设备下且 `device_point.enabled=1`。
- 拒绝原因集合：`INVALID_JSON`、`INVALID_DEVICE_ID`、`DEVICE_MISMATCH`、`UNKNOWN_DEVICE`、`DEVICE_DISABLED`、`UNKNOWN_POINT`、`POINT_DISABLED`、`REGISTRY_UNAVAILABLE`。
- `pointKey` 缺失或空白时，沿用既有兼容规则回落为 `value`。
- 被拒绝的数据在入队前丢弃，不写 `device_data`、不占队列、不进入死信 JSONL；只记录日志和内存计数。
- 设备/点位注册表快照：启动加载、默认每 30 秒刷新、管理接口修改设备或点位提交后立即刷新；快照未命中时回源数据库查询一次，无效结果进入默认 5 秒负缓存；回源失败按 `REGISTRY_UNAVAILABLE` fail-closed 拒绝。
- WARN 日志按 `(reason, deviceId, pointKey)` 60 秒节流并记录 `suppressed` 数量；周期性输出接收/拒绝汇总。
- 校验仅发生在接收时刻，不回溯丢弃已入队数据；删除设备/点位不删除历史数据。
- 当前阶段**不修改数据库表结构/FK，不修改驱动代码**。
- 当前阶段**不校验**任务覆盖、`writable`、`value` 是否缺失/NaN/Infinity/数值合理性。

### 1.3 历史阶段范围（Testcontainers 测试基础设施，已通过预览确认并已实现）
【对话意图】用户在“探讨下一步做什么”后选定“从 Testcontainers 开始、按‘先预览再动手’的流程走”，随后回复“确认，按这个方案开始实施。docker已经启动了”。批准的范围包括：
- 用 Testcontainers 让两个模块的 Spring 上下文测试自包含：
  - `iot-platform`：MySQL `mysql:8.0`（通过 `MountableFile` 把仓库 `sql/schema.sql`、`sql/02_device_task.sql` 复制到容器 `/docker-entrypoint-initdb.d/01_schema.sql`、`02_device_task.sql` 初始化）+ EMQX `emqx/emqx:6.3.3`；
  - `modbus-driver`：EMQX `emqx/emqx:6.3.3` + JDK `com.sun.net.httpserver.HttpServer` 配置桩（127.0.0.1 随机端口返回空配置快照，替代对 8080 的访问）。
- 新增 `test` profile 配置 `application-test.yaml`（两个模块各一份）；测试配置与本地 `application.yaml` 隔离，测试不读取、不依赖本地配置。
- `@DynamicPropertySource` 注入容器随机端口；静态单例容器每个测试 JVM 只启动一次，结束后由 Testcontainers Ryuk 清理。
- Maven `<testcontainers.version>1.21.4</testcontainers.version>` 覆盖 Spring Boot 3.3.5 默认的 1.19.8（Docker 29 要求 API ≥ 1.40）。
- `iot-platform/pom.xml` 增加 `<testResources>`，把仓库根目录 `sql/` 复制到测试 classpath 的 `db/`，容器初始化复用同一份 SQL 脚本。
- 测试改为自包含断言（校验随机映射端口、容器内种子数据、配置桩请求次数）。
- 当前阶段**不修改生产代码、不改 `sql/`、不改 `docker-compose.yaml`、不写 CI 配置，不动本地 `.env`/`application.yaml` 与现有项目容器**。

### 1.4 历史阶段范围（GitHub Actions CI，已实现并由后续提交增强）
【对话意图】用户说“下一步进行 ci”；助手给出 CI 方案预览后，用户回复“实验并验证后直接提交推送，同时更新交接文档”。批准的范围包括：
- 新增 `.github/workflows/ci.yml`（唯一新增文件）：push 到 `main`、PR 到 `main`、`workflow_dispatch` 触发；在 `ubuntu-latest` 上以矩阵并行运行 `iot-platform` 与 `modbus-driver` 两个模块；
- Temurin 17 + `actions/setup-java@v4` Maven 缓存（`cache-dependency-path: '**/pom.xml'`）；每个矩阵 job 在各自模块目录执行 `mvn -B -ntp test`（后续 `bc95e51` 已升级为 Temurin 21）；
- 失败时用 `actions/upload-artifact@v4` 上传 `${{ matrix.module }}/target/surefire-reports/`；
- `permissions: contents: read`、同分支并发取消（`concurrency` + `cancel-in-progress: true`）、`timeout-minutes: 20`、`fail-fast: false`；
- README 顶部增加 CI 徽章，更新已知限制与路线图（拆出“GitHub Actions CI”已完成项与“完整业务集成测试”待办项）；
- 不修改生产代码、两个 `pom.xml`、`sql/`、`docker-compose.yaml`、本地配置；交接文档同步更新。

### 1.5 已有阶段范围（安全模块：Redis Token、RBAC 与操作审计，已实现）
【代码事实】提交 `27dafad`（`68 files changed, 2847 insertions(+), 31 deletions(-)`），包含 `sql/03_security.sql`、平台 `security/`/`audit/`/`annotation/`/安全管理控制器与服务、`docker-compose.yaml` 新增 Redis 7（`6380:6379`）及测试 `SecurityIntegrationTest` 等：
- 认证：Redis 不透明 Token 会话（`token:{token}` + `user:tokens:{userId}`），滑动过期默认 7200s；`AuthFilter` 校验 `Authorization: Bearer <token>`；白名单仅 `POST /api/auth/login` 与 `GET /api/collector/config`；缺少/无效 Token 返回 `401`，Redis 访问异常返回 `503`。
- 授权：`@RequirePerm` + `PermissionInterceptor` 按用户权限集合校验，权限不足返回 `403`；用户权限缓存 `perm:user:{userId}` 默认 1800s，角色/权限/用户变更后主动失效；`kickOutAll` 支持注销用户全部会话。
- 账号与 RBAC：BCrypt 密码；内置 `admin`（全部 29 项权限）与 `operator`（`device:view`、`point:view`、`task:view`、`data:view`、`control:execute`）；初始管理员 `admin / admin123`（开发种子）；用户/角色/权限 CRUD 与绑定关系管理；`POST /api/auth/changePassword` 改密后注销该用户全部 Token。
- 操作审计：`@OperateLog` AOP 采集操作人、模块、动作、请求参数/响应结果/耗时/异常；`AuditLogAsyncWriter` 经 `auditLogExecutor`（core 2 / max 8 / queue 200，CallerRunsPolicy，停机等待 10s）异步写入 `sys_operate_log`；`logId` 唯一索引幂等；分页查询 `GET /api/audit/logs`（`log:view`）；被权限拦截的 `403` 与登录失败不产生审计。
- 测试/构建：`SecurityIntegrationTest` 覆盖白名单、登录/登出/me、operator 只读边界、改密踢出、审计异步写入、RBAC CRUD 与缓存失效；平台加入 `spring-boot-starter-data-redis`、`spring-boot-starter-aop`、`spring-security-crypto`、`mybatis-plus-jsqlparser`、`mapstruct`。

### 1.6 已有阶段范围（设备在线状态：心跳、MQTT 遗嘱与采集健康，已实现）
【代码事实】提交 `2c3c04b`（`38 files changed, 2303 insertions(+), 46 deletions(-)`）与修复 `54cf1af`（1 文件 +1/-1），包含 `sql/04_device_status.sql`、驱动 `HeartbeatPublisher`/`DeviceHealthTracker`/`MqttGateway` 增强、平台 `DeviceStatusIngestor`/`DeviceStatusServiceImpl` 及 `DeviceStatusIntegrationTest` 等：
- 驱动每 10s 向 `device/{deviceId}/heartbeat` 发布 `deviceId/collectorId/timestamp/modbusReachable/lastCollectSuccessAt`；采集器状态发布 retained `collector/{collectorId}/status`：连接/重连为 `ONLINE/CONNECTED`，MQTT 遗嘱为 `OFFLINE/LWT`，优雅停机为 `OFFLINE/SHUTDOWN`。
- 平台订阅 `device/+/heartbeat` 与 `collector/+/status`；`DeviceStatusIngestor` 有界队列按设备合并最新心跳，由单线程 `device-status-consumer` 批量条件更新；采集器状态持久化 `collector_status` 并按 `(timestamp, status_time)` 丢弃迟到旧消息；采集器离线/超时/禁用分别写 `COLLECTOR_OFFLINE`/`HEARTBEAT_TIMEOUT`/`DISABLED` 等离线原因。
- 边界：未知/已删除/禁用设备心跳不误更新；禁用立即离线，重新启用后需平台接收时间晚于禁用 `offline_at` 的新心跳才恢复在线；更新设备不覆盖状态字段；状态只保留最近快照，不保留变更历史（该阶段事实；`b622f25` 起新增 `device_status_history` 记录 online 翻转历史，见 1.10）。
- 时区修复：`DeviceStatusServiceImpl.toTimestamp` 统一使用 `Timestamp.from(value.atZone(ZoneId.of("Asia/Shanghai")).toInstant())`，修复 UTC 环境下 CI 失败（`54cf1af`）。

### 1.7 历史阶段范围（控制指令生命周期，已通过预览确认并已实现）
【对话意图】用户确认了指令生命周期方案，并明确“把 TIMEOUT 更新为实际 SUCCESS/FAILED，并标记 lateAck=1、保留 timeoutAt”，随后说“docker已经启动，上面的方案确认，开始写代码”；完成后要求“确认提交推送”。
【代码事实】提交 `8dcee35`（`33 files changed, 2451 insertions(+), 148 deletions(-)`），包含 `sql/05_command.sql`、平台 `command/`、`DeviceCommandServiceImpl`、`CommandController`/`ControlController` 调整、驱动 `CommandHandler`/`MqttGateway` 调整及集成/单元测试：
- 下发：`POST /api/devices/{deviceId}/points/{pointKey}/control` 依次校验设备启用、点位启用、`writable=true`、任务覆盖、控制值合法与 MQTT 发布端已连接；生成 UUID `commandId`，先插入 `device_command`（`SENT`）再发布 `device/{deviceId}/cmd`，返回 `202 Accepted`（`commandId/deviceId/pointKey/value/status/attempt/topic`）。
- 平台状态机：状态 `SENT/SUCCESS/FAILED/TIMEOUT`；ACK 经 `CommandAckIngestor` 校验后入有界队列（默认 1000），单线程 `command-ack-consumer` 用条件 SQL CAS 更新；`retryable=true` 的 `FAILED` 只记录错误并保持 `SENT` 等待重试；达到最大尝试次数或不可重试失败进入 `FAILED`；扫描任务按 `next_retry_at` 抢占重试（`attempt+1`）或达到上限标记 `TIMEOUT`（`ACK_TIMEOUT`）；`TIMEOUT` 后迟到 ACK 覆盖为实际 `SUCCESS/FAILED`、`lateAck=1` 并保留 `timeoutAt`；`expiresAt = created + ackTimeoutMs * maxAttempts + 5000`。
- 驱动：`command-handler` 单线程有界队列（容量 100）执行；校验过期/点位存在/只读/控制值后写寄存器；永久失败 `COMMAND_EXPIRED/POINT_NOT_FOUND/POINT_READONLY/INVALID_VALUE`，可重试失败 `DEVICE_UNREACHABLE/CHANNEL_BUSY/MODBUS_IO_ERROR`，永久不缓存 `MODBUS_PROTOCOL_ERROR/INTERNAL_ERROR`；`SUCCESS` 与确定性永久失败按 `commandId` 缓存（默认 120s、上限 4096）；无 `commandId` 旧指令记 WARN 丢弃；停机先 drain 指令执行器再发 `OFFLINE/SHUTDOWN`。
- 测试：平台 `DeviceCommandIntegrationTest`（6）、`CommandAckIngestorTest`（3）；驱动 `CommandHandlerTest`（10）、`MqttGatewayIntegrationTest`（2）；`DeviceCommandIntegrationTest` 在 UTC 时区专项 6/6 通过。

### 1.8 历史阶段范围（契约冻结与 API 标准化，`5d59e68`，已实现）
【对话意图】用户要求完成分页标准化与统一成功响应，含权限/OpenAPI 预览，审核后提交；随后确立“对话内交互式 diff 审核”流程（左列文件、绿增红删，不生成 .md 预览文件）。
【代码事实】提交 `5d59e68`（27 files +547/-43），新增 `sql/06_contract.sql`、`GlobalResponseAdvice`、`OpenApiConfig`、`ApiResponse`、`PageRequest`/`PageResult`：
- 成功响应统一包裹 `ApiResponse{code:0,message:"ok",data,timestamp}`（`ResponseBodyAdvice`）；`ApiError`/已是 `ApiResponse`/`String` 返回值不二次包裹；驱动配置快照 `/api/collector/config` 与 `/v3/api-docs`、`/swagger-ui`、`/webjars` 文档路径排除。
- 全部列表接口（设备/点位/任务/用户/角色/权限/审计日志）统一 `PageRequest(page,size)`（默认 1/20，size 上限 100）+ `PageResult{records,total,page,size}`。
- springdoc OpenAPI 3 + Swagger UI（`/v3/api-docs`、`/swagger-ui.html`），文档端点加入 `AuthFilter` GET 白名单。
- `GET /api/commands/{commandId}` 权限由 `control:execute` 拆分为独立 `command:query`（`sql/06_contract.sql` 幂等补权限并给 operator 补授）；权限总数 29→30。
- 新增 `ApiContractTest`（3）、`OpenApiContractTest`（1）。
- 该提交 CI run `50731418062` 失败：驱动侧 `MqttException: Connection lost / EOFException`（EMQX 容器端口已监听但 MQTT 协议栈未就绪的启动竞态），由 `3812d4c` 的首次连接重试修复。

### 1.9 历史阶段范围（数据面收敛：value 校验、MQTT 重试、eventTime 幂等、DeadLetterStore 抽象，`3812d4c`/`9500902`/`cd7349c`，已实现）
【对话意图】用户确认按方案推进数据层收敛；讨论过去重键 `deviceId+pointKey+eventTime` 与 `+seq` 的取舍后选定 eventTime 方案，并要求注意存量 NULL 回填默认值；随后继续 DeadLetterStore 接口抽象。
【代码事实】
- `3812d4c`（10 files +264/-4）：`IngestMessageValidator` 增加 value 校验，拒绝原因新增 `VALUE_MISSING`、`VALUE_NOT_FINITE`（NaN/Infinity），枚举共 10 项；仍不校验数值范围（点位无 min/max 元数据）。驱动 `MqttGateway` 首次连接指数退避重试（`MqttProperties.connectRetryBaseDelayMs=500`、`connectRetryMaxDelayMs=5000`，默认 5 次），每次重试重建客户端隔离半连接状态；只作用于首次连接，建连后断线仍由 Paho `automaticReconnect` 处理。`MqttGatewayTest` 2→7。
- `9500902`（14 files +280/-12）：`sql/07_dedup_event_time.sql` 给 `device_data` 加 `event_time DATETIME(3)` 列 + 唯一键 `(device_id,point_key,event_time)`；存量 NULL 用 `1970-01-01 + id 秒` 回填保证互异（不用 received_at+id 秒，避免恰好碰撞），回填后改 NOT NULL。驱动 `CollectorTaskExecutor`/`MqttGateway` 上报采集时刻 `eventTime`（重投不变）；平台 `IngestMessageValidator` 解析 ISO-8601 `eventTime`，缺失/非法回退接收时间；`DeviceDataMapper.insertIgnoreBatch/insertIgnoreOne` 用 `INSERT ... ON DUPLICATE KEY UPDATE id=id` 幂等写入，MQTT 重投不重复落库。新增 `DeviceDataDedupIntegrationTest`（3）。
- `cd7349c`（7 files +225/-24）：`DeadLetterWriter` 重构为 `JsonlDeadLetterStore`，抽出 `DeadLetterStore` 接口 + `DeadLetterRecord` 记录模型 + `DeadLetterErrorType` 原因分类，失败域隔离（死信写入失败不影响主流程）；新增 `JsonlDeadLetterStoreTest`（3）。

### 1.10 历史阶段范围（控制面收敛与状态翻转原子化，`b622f25` + `bc0093c`，已实现）
【对话意图】用户提出控制面收敛五项需求：状态历史、指令列表/取消/重试、ACK 语义、离线策略、队列监控；CI 失败后用户粘贴日志要求修复。
【代码事实】
- `b622f25`（20 files +771/-17）：`sql/08_device_status_history.sql` 新增 `device_status_history`（仅 `online` 真正翻转时写一条，含 reachable/offline_reason/collector_id/changed_at）；`GET /api/devices/{deviceId}/status/history` 分页查询（`device:view`）；`GET /api/commands` 分页列表（按设备/状态过滤，`command:query`）、`POST /api/commands/{commandId}/cancel`（仅 `SENT`，`control:execute`）、`POST /api/commands/{commandId}/retry`（新建指令、原记录保留，`control:execute`）；`CommandProperties.offlinePolicy`（`OfflinePolicy.LENIENT` 默认等 ACK 超时 / `STRICT` 离线快速拒绝）；ACK/心跳队列满丢弃计数与 WARN 节流；CI actions 升级 checkout@v5 / setup-java@v5。新增 `CommandManagementIntegrationTest`（5）、`DeviceStatusHistoryIntegrationTest`（2）。
- 该提交 CI run `50994532424` 失败：`DeviceStatusHistoryIntegrationTest` 历史重复（Expected size 1 but was 3）与分页计数（expected 3 but was 2），根因 UTC 环境时区错位 + 先查后改并发窗口。
- `bc0093c`（2 files +44/-21）修复：`DeviceStatusServiceImpl` 目标查询加 `ORDER BY device_id FOR UPDATE` 行锁，离线/超时逐行条件 UPDATE 且仅 `updated>0` 才写历史；`applyHeartbeats/markDisabled/markHeartbeatTimeouts` 加事务异常回滚；测试时间统一 `Asia/Shanghai` 并避开扫描窗口。CI run `51019717256` 绿；UTC 复跑专项 2/2 通过。

### 1.11 历史阶段范围（死信重放与 MySQL 化，`b5fa2b3`，已实现）
【对话意图】用户要求死信重放 + 管理接口，重放后再入库已有幂等，需处理重放仍失败时避免死信循环入队；JSONL 改 MySQL 表；并明确“提交格式不用加 feat，参考之前的提交”。
【代码事实】提交 `b5fa2b3`（20 files +1437/-65）：
- `sql/09_dead_letter.sql`：`device_data_dead_letter` 表，唯一键 `(device_id,point_key,event_time)` 与 `device_data` 幂等键一致，`status`（PENDING/RESOLVED/ABANDONED）、`replay_count`、`attempts`、`last_error` 等；新增权限 `deadletter:view`/`deadletter:replay`（权限总数 30→32，admin 全量），`AuditModule.DEAD_LETTER`。
- `MysqlDeadLetterStore`（`@Primary`）写表，同键重复失败原地 UPSERT（`attempts` 取历史最大），**不改写 status/replay_count**（终态不复活）；写表失败降级 `JsonlDeadLetterStore` 追加 JSONL。`DeadLetterProperties`：`max-replay-attempts=5`、`replay-batch-limit=50`、`max-replay-batch-limit=200`。
- `IngestErrorClassifier` 入库与重放共用异常分类；`DeadLetterService(Impl)` + `DeadLetterController`（`/api/dead-letters`：分页列表/详情/单条重放 202/批量重放/放弃）。
- **防循环四层**：唯一键去重原地 UPSERT → 重放走独立事务直接幂等单行插入、不进内存队列（不触发 QUEUE_OVERFLOW 二次死信）→ 重放失败只累加当前行 `replay_count`/`last_error`、不调 `deadLetterStore.write` → 达上限转 `ABANDONED` 终态后拒绝重放（409）；重放前 `WHERE status='PENDING' AND replay_count < max` 条件更新原子抢额度。
- 新增 `DeadLetterReplayIntegrationTest`（10）、`MysqlDeadLetterStoreTest`（6）。CI run `51054363616` 绿。**自本提交起提交信息不加 Conventional 前缀**。

### 1.12 当前最新阶段范围（实时看板 WebSocket 后端，`c8bf315`，已实现，仅后端无前端）
【对话意图】用户要求“封装 WebSocket 做实时看板的后端接口，不做任何前端的内容”，先给实现思路、代码经预览审核后再提交推送；确认三类消息（实时数据/设备状态/指令状态）、默认全量 + 可选 deviceId/topic 过滤、query token 优先兼首帧 auth、原生 WebSocket 不用 STOMP。用户随后贴出 10 点审查清单要求“只检查不改代码”，检查后选择 **B 方案**（补低成本加固项再提交）。
【代码事实】提交 `c8bf315`（31 files +2743/-4），`pom.xml` 增 `spring-boot-starter-websocket`：
- 端点 `GET /ws/dashboard`（`WebSocketConfig` + `WebSocketProperties`，`iot.websocket` 配置块）；下行统一信封 `{type,timestamp,payload}`，业务消息 `data`/`device_status`/`command_status`，控制应答 `welcome`/`subscribed`/`unsubscribed`/`pong`/`error`。
- 鉴权：握手拦截器校验 query token（401/403/503）；无 token 放行升级但标记未认证，须在 `auth-timeout-ms`（默认 5000ms）内发首帧 `{"type":"auth","token":"..."}`（失败 4001、超时 4002、失效 4003）；未认证不推送/禁订阅；`AuthFilter` 对 WS 握手路径 GET 放行（浏览器 WS 不能带自定义头）。
- 权限按主题裁剪：`DATA→data:view`、`DEVICE_STATUS→device:view`、`COMMAND_STATUS→command:query`，**不新增权限种子**；已建连会话按 `session-check-interval-ms`（60s）复核 token/权限，收窄即时生效。
- 订阅语义：字段缺省=该维度不变，空数组=重置为不过滤，非空数组 subscribe 取并集、unsubscribe 取差集；越权/未知主题返回 `BAD_SUBSCRIPTION` 且不改既有过滤。
- 可靠性：业务只发领域事件（`RealtimeDataEvent` 一次 flush 一条批量事件、`DeviceStatusChangedEvent`、`CommandStatusChangedEvent`）→ `@TransactionalEventListener(AFTER_COMMIT, fallbackExecution=true)` 桥接 → 独立推送线程池（core 2/max 4/queue 2000，满则丢弃计数，绝不回压 MQTT 回调与入库 flush）；单会话 `ConcurrentWebSocketSessionDecorator`（10s/512KB，TERMINATE）超限断开慢客户端；无会话时跳过序列化。
- B 方案加固：容器级 `session-idle-timeout-ms=120000` + 文本缓冲 8KB（`LenientServerContainerFactoryBean` 守卫子类，MockMvc 模拟容器无 `ServerContainer` 属性时跳过）；`DashboardSessionRegistry` `@PreDestroy` 以 1001 GOING_AWAY 关闭全部会话；`allowed-origins` 默认 `{}` 仅同源（原 `"*"`）；`DashboardSession.send` 显式捕获 `SessionLimitExceededException`（继承 RuntimeException，原 catch 接不住）。
- **开关语义**：`iot.websocket.enabled=false` 只不注册端点，推送线程池 Bean 始终注册（否则无条件的 `DashboardPushService` 启动失败）。
- 业务侵入极小：`DeviceDataServiceImpl` flush/逐条降级成功、`DeviceStatusServiceImpl.writeHistory`、`DeviceCommandServiceImpl` 受理/ACK/取消/超时/重试处各加事件发布。
- 测试：ws 包单元 51 项（Session 9、Handshake 8、Push 8、Handler 19、Registry 4、EventListener 3）+ `WebSocketConfigTest` 7 + `DashboardWebSocketIntegrationTest` 11（RANDOM_PORT 真实 Tomcat + `StandardWebSocketClient`，`@MockBean DataSubscriber` 避免 clientId 争用，含容器参数断言）。
- 已知限制（README 已声明）：单实例进程内广播、断线不补发、队列满/慢客户端丢弃或断开，看板为尽力而为视图，完整性以 `device_data` 为准；概览统计广播、REST 首屏快照、最新值合并/优先级节流属范围外留后续。

### 1.13 后续方向与推荐顺序（尚未实施）
【对话意图】此前讨论的顺序为 Testcontainers → CI → 接口安全 → 设备在线/离线 → 指令 ACK 生命周期 → 契约冻结/数据面/控制面/死信治理 → 实时看板后端，均已完成。README roadmap 当前未完成项：
- 看板前端（ECharts）与阈值告警；
- JWT 无状态鉴权（当前为 Redis Token 会话，可即时吊销，暂不替换）；
- 完整业务集成测试（入库连接故障回队与批量降级等仍缺）；
- 看板增强候选（审查清单中范围外项）：概览统计定时广播、REST 首屏快照接口、高频数据最新值合并/优先级节流；
- 其他此前讨论：多驱动实例横向扩展、平台多实例消息总线汇聚、审计/死信/指令归档清理放到更后面。下一阶段由用户选择，不得自行开工。

## 2. 用户明确约束

> 以下引号内尽量保留原话；原话中的拼写如 `@ReDestory`、`igonore`、`websoket`、`Springsecurity`、`RABC` 系对话原文/摘要保留。

1. 修改前预览、确认后再动代码：
   - “先给我预览再正式进行修改文件”
   - “先给入库质量检查的预览”
   - “按此实现”
   - “确认预览 按这个方案改 提交推送”
   - “先探讨方案不必给出代码”
2. 提交/推送控制：
   - “推送前先由我审核后再进行推送”
   - “更新交接文档并提交推送”（Testcontainers 阶段完成后用户原话）
   - “下一步进行ci”“实验并验证后直接提交推送，同时更新交接文档”（CI 阶段用户原话）
   - 仅在用户明确要求“提交并推送……”时执行 Git 提交或推送；用户曾在迁移前要求“请暂停当前任务，不要继续写代码/改文件”，随后明确要求“先把修改和新增的代码提交推送，然后再把交接文档保存到本地文件方便新会话引用”。
3. 配置文件与敏感文件：
   - “帮我把.env文件加入.igonore，同时编写配置示例文件（不影响我原本没有git的配置文件发挥作用）……确保一定不影响我原本文件的启动，配置示例文件和我原本的配置文件，只有我原本的配置文件发挥作用”
   - 不得提交 `.env`、本地 `application.yaml`/`application.yml`、`data/dead-letter/`、`iot-code.jpg`。
   - `.gitignore` 当前覆盖了 `.env`、`**/application.yaml`、`**/application.yml`、`**/data/dead-letter/`；`iot-code.jpg` 不在 `.gitignore` 中，当前根目录未发现该文件，仍应视为禁提交文件。
4. 入库失败与队列策略（早期约束原文）：
   - “第一死信存储，采用本地JSONL……”
   - “第二，ConcurrentLinkedQueue这个队列加入容量限制，溢出转死信”
   - “第三，退避持续重试的意思是间隔一会儿再进行重试吗……退避时间你来合理的决定，采用退避持续重试直到队列满”
   - “第四采用TransactionTemplate包住批量插入，重试参数就按单条3次，退避1s-30s。同时驱动侧引入lombok依赖，然后将Config包下的配置类使用@Data注解”
5. 优雅关闭（早期约束原文）：
   - “使用@ReDestory注解，其中驱动侧的关闭涉及到与modbus模拟器断开连接，这里需要加锁而且是trylock锁……如果没有拿到锁……直接给出获取锁超时，放弃断开modbus模拟器连接的日志信息。”
   - “MQTT采集器关闭那里，使用interrupt唤醒采集线程后，也需要使用collectThread.join(6000)来等待采集线程完成工作。”
   - “平台侧只需关闭MQTT，将client变量提为成员变量，和驱动侧关闭MQTT的逻辑是一致的。”
6. 分阶段实施：
   - “先范围校验，再覆盖校验，拆成两次”
   - “先给覆盖校验的预览”
   - “先写范围校验代码再写覆盖校验代码，请开始写”
   - “审计放在Springsecurity+JWT+过滤器阶段再加可以吗……下一阶段做范围校验，然后再做覆盖校验，再做入库质量检查：未知设备和点位”
7. 入库质量检查阶段经预览确认的附加边界：
   - 不改表结构、不加外键、不改驱动；
   - 被拒绝报文不进入死信；
   - 只做设备/点位质量校验，不扩展到数值质量校验。
8. Testcontainers 阶段经预览确认的附加边界：
   - 用户回复：“确认，按这个方案开始实施。docker已经启动了”；
   - 不改生产代码、不改 `sql/`、不改 `docker-compose.yaml`、不写 CI 配置、不动本地 `.env`/`application.yaml`、不动现有项目容器；
   - 测试需要 Docker Desktop 运行；提交推送按用户明确要求“更新交接文档并提交推送”执行。
9. CI 阶段经预览确认的附加边界：
   - 用户回复：“实验并验证后直接提交推送，同时更新交接文档”；
   - 新增 `.github/workflows/ci.yml`，仅小改 `README.md`；不改生产代码、两个 `pom.xml`、`sql/`、`docker-compose.yaml`、本地配置；
   - GitHub Actions 首轮运行结果需推送后在 GitHub 页面确认，不能仅凭本地验证宣称 CI 已通过（推送后已确认 run `50011812148` 通过，见 5.7）。
10. 环境/数据安全（此前对话约束，来自摘要）：
   - 未经确认不得删除 MySQL 数据卷或执行 `docker compose down -v`；
   - 不要影响本地原有 `application.yaml` 的启动；
   - 测试后需清理临时数据与临时进程。
11. 安全、设备状态与指令生命周期阶段延续的边界：
   - 不清空 `device_data` 历史数据，不随意删除旧 `sim-01/humidity`、`sim-02/temperature` 行；
   - 不动、不停本机 6379 上的 `redis-server`（项目 Redis 使用 Compose 映射端口 6380）；不操作无关的 `docker-*`/dify 容器及其他项目进程（如历史上占用 8080 的 `TomShopApplication`）；
   - 不提交/暂存 `.env`、本地 `application.yaml`/`application.yml`、`data/dead-letter/`、`iot-code.jpg`；不覆盖已有本地 `application.yaml`；不把 `.example.yaml` 改为自动加载名；
   - 测试后清理临时数据、临时点位与临时进程；不宣称未实际观察到的验证结果（尤其 CI 需以 GitHub Actions 实际 run 结果为准）；
   - 时间写入数据库统一按 `Asia/Shanghai` 转为 `Timestamp`（不依赖 JVM 默认时区），避免 UTC 环境偏差；
   - 修改前先预览并获确认；仅在用户明确要求时 `git commit` / `git push`（例如指令生命周期阶段的“确认提交推送”、本次文档更新的“确认更新吧，更新完成后，提交并推送”）；
   - 用户使用中文交流，Memory 更新等持久化内容也必须使用中文。
12. 平台治理与实时看板阶段新增的协作约定（2026-12-21 至 12-23）：
   - **提交信息格式**：用户原话“提commit交格式不用加feat，参考之前的提交”——自 `b5fa2b3` 起提交信息用中文动词开头（如“新增死信重放与管理接口，死信存储改为 MySQL 表”），不加 `feat:`/`fix:`/`refactor:` 前缀；历史带前缀提交保留原样。
   - **审核方式**：用户要求“以后用对话内交互 diff”——实现+测试完成后在对话内渲染交互式 diff（左列文件列表、绿增红删），不生成 REVIEW_PREVIEW.md 等预览文件；用户审核通过后才 commit/push。
   - **固定流程**：先实现+测试 → 对话内 diff 审核 → 用户确认 → 提交推 main → 核对 CI（以 `gh run list/watch` 实际结果为准）。
   - WebSocket 阶段用户原话：“下一步做封装websoket做实时看板的后端接口，不做任何前端的内容，给出代码实现思路（这个模块应该很简单），写好代码经过我预览审核后再进行提交推送”；审查清单核对时明确“只检查不改代码”；随后“选择B.”批准补低成本加固项。
13. 推送通道（本机代理环境，2026-12-23 实测）：
   - `github.com` 被代理映射到 `198.18.0.x` 假 IP，SSH 22 被断开；首选 `git push ssh://git@ssh.github.com:443/changmenhaihu/IOT_lhy.git main:main`（可能连续多次被断开，不要死磕）。
   - 备选（本轮实测可靠）：清除代理环境变量后 HTTPS 直连 `unset HTTP_PROXY HTTPS_PROXY http_proxy https_proxy ALL_PROXY all_proxy && git -c http.proxy= -c https.proxy= push origin main:main`，凭据走 Git Credential Manager；fetch 同样清代理。
   - 推送后 fetch 刷新 `origin/main` 并核对 `git rev-list --left-right --count origin/main...HEAD` 为 `0 0`。
14. 死信与看板阶段经确认的附加边界：
   - 重放失败**不得再生成新死信**（防循环）；重放不进内存缓冲队列；终态 RESOLVED/ABANDONED 不被 UPSERT 复活；
   - 看板只做后端推送，不做任何前端；不新增权限种子（复用 data:view/device:view/command:query）；
   - 推送不得回压 MQTT 回调与入库 flush；事务回滚不推（AFTER_COMMIT）；
   - 概览统计、REST 首屏快照、最新值合并/优先级节流明确留作下一迭代，不在本轮范围。

## 3. 技术栈、依赖与运行环境

### 3.1 当前机器环境（2026-12-23 文档更新时核对）
- OS：Windows 11，Git Bash shell 环境。
- Java：OpenJDK `21.0.11`（Temurin `21.0.11+10-LTS`）；两个 `pom.xml` 的 `<java.version>` 均为 `21`（`bc95e51` 升级）。
- Maven：Apache Maven `3.9.16`，Maven home `G:\projects\develop\apache-maven-3.9.16`；**本地仓库在 `G:/maven-repo`**（settings.xml 配置，不是默认 `~/.m2/repository`；查 jar/类签名时去 G 盘找）。
- Docker：Docker Desktop 已运行（本轮 Testcontainers 全量回归正常）；Server 版本此前核对为 `29.8.0`，API `1.56`，MinAPI `1.40`。
- 当前容器状态（2026-12-23 只读核对，相对时间会随环境变化）：
  - 项目容器：`my-modbus-sim` 运行中（`Up 42 minutes`）；`my-mysql` `Exited (0) 4 days ago`；`my-emqx` `Exited (0) 4 days ago`；`my-redis` 未运行。
  - 无关容器：dify `docker-*` 容器 16 个运行中（nginx/worker/api/agent_backend/plugin_daemon/api_websocket/worker_beat/sandbox/ssrf_proxy/web/agent_ssrf_proxy/local_sandbox/redis/db_postgres/weaviate 等），一律不要操作。
  - Testcontainers 残留：全量回归结束后由 Ryuk 自动清理，不要手工删除。
- 当前端口（2026-12-23 实测）：`3306` 监听（PID 9372，非本项目 Compose 的本地/其他服务占用）；`127.0.0.1:6379` 监听（本机 `redis-server`，PID 7256，禁止停止）；`1502/1883/18083/3307/6380/8080/8081` 未见监听（`my-modbus-sim` 虽运行中，本轮 netstat 未观察到 1502 映射监听，手工 E2E 前需重新核对）。
- 镜像/版本：Testcontainers 使用 `mysql:8.0`、`emqx/emqx:6.3.3`、`redis:7`、`testcontainers/ryuk:0.12.0`。
- 代理环境：`HTTP_PROXY/HTTPS_PROXY=http://127.0.0.1:7553`（端口会变），GitHub 推送需按 2.13 的通道约定处理。
- 说明：本地数据库自 2026-12-16 停写前只读查询后未再查询；`my-mysql` 停止中，不能把历史数据状态当作当前实时状态。

### 3.2 Maven 依赖
【代码事实】`iot-platform/pom.xml`：
- parent：`org.springframework.boot:spring-boot-starter-parent:3.3.5`
- Java：`<java.version>21</java.version>`
- 属性：`<testcontainers.version>1.21.4</testcontainers.version>`（覆盖 Boot 3.3.5 默认管理的 1.19.8；Docker 29 要求 API ≥ 1.40）、`<springdoc.version>2.6.0</springdoc.version>`（`5d59e68` 新增）、`<mybatis-plus.version>3.5.9</mybatis-plus.version>`、`<mapstruct.version>1.6.3</mapstruct.version>`、`<lombok-mapstruct-binding.version>0.2.0</lombok-mapstruct-binding.version>`。
- 依赖：
  - `spring-boot-starter-jdbc`、`spring-boot-starter-web`、`spring-boot-starter-validation`
  - `spring-boot-starter-websocket`（`c8bf315` 新增，原生 WebSocket，无 STOMP/SockJS）
  - `org.springdoc:springdoc-openapi-starter-webmvc-ui:2.6.0`（`5d59e68` 新增，OpenAPI 3 + Swagger UI）
  - `spring-boot-starter-data-redis`、`spring-boot-starter-aop`、`org.springframework.security:spring-security-crypto`
  - `com.mysql:mysql-connector-j`（runtime）
  - `spring-boot-starter-test`、`spring-boot-testcontainers`、`org.testcontainers:junit-jupiter`、`org.testcontainers:mysql`（test）
  - `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5`
  - `com.baomidou:mybatis-plus-spring-boot3-starter:3.5.9`、`com.baomidou:mybatis-plus-jsqlparser:3.5.9`（分页插件 3.5.9+ 需独立引入）
  - `org.mapstruct:mapstruct:1.6.3`、`org.projectlombok:lombok`（optional）
- build：`<testResources>` 在 `src/test/resources` 之外，把 `${project.basedir}/../sql` 复制到测试 classpath 的 `db/`（容器初始化复用仓库 9 个 SQL 脚本）；`maven-compiler-plugin` 配置 `lombok`、`lombok-mapstruct-binding`、`mapstruct-processor` 注解处理器。

`modbus-driver/pom.xml`：
- parent：Spring Boot `3.3.5`，Java `21`
- 属性：`<testcontainers.version>1.21.4</testcontainers.version>`
- 依赖：`spring-boot-starter`、`spring-web`、`spring-boot-starter-json`、`spring-boot-starter-test`（test）、`spring-boot-testcontainers`（test）、`org.testcontainers:junit-jupiter`（test）、`org.projectlombok:lombok`（optional）、`com.intelligt.modbus:jlibmodbus:1.2.9.7`、`org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5`。

### 3.3 基础设施配置
【代码事实】`docker-compose.yaml`：
- `emqx`：镜像 `emqx/emqx:latest`，容器名 `my-emqx`，端口 `1883:1883`、`18083:18083`。
- `mysql`：镜像 `mysql:8.0`，容器名 `my-mysql`，端口 `3307:3306`；环境变量 `MYSQL_ROOT_PASSWORD: ${MYSQL_ROOT_PASSWORD}`、`TZ: Asia/Shanghai`；命名卷 `mysql-data:/var/lib/mysql`；顶层声明 `volumes: mysql-data:`。
- `redis`：镜像 `redis:7`，容器名 `my-redis`，端口 `6380:6379`；注释说明本机 6379 被本地 `redis-server` 占用，因此映射 6380。
- `modbus-sim`：镜像 `oitc/modbus-server:latest`，容器名 `my-modbus-sim`，端口 `1502:5020`，`restart: always`。
- `.env.example` 内容：`MYSQL_ROOT_PASSWORD=123456`；本地 `.env` 存在（Git 忽略）。
- 数据库：MySQL `iot_platform`，SQL 脚本共 9 个：
  - `sql/schema.sql`：建库与 `device_data`；
  - `sql/02_device_task.sql`：`device`、`device_point`、`collection_task` 与 `sim-01` 示例数据；
  - `sql/03_security.sql`：`sys_user`、`sys_role`、`sys_permission`、`sys_user_role`、`sys_role_permission`、`sys_operate_log` 及 29 项权限、内置角色/管理员种子（`27dafad` 新增）；
  - `sql/04_device_status.sql`：`device` 在线/采集健康/离线字段与索引、`collector_status` 表，幂等（`2c3c04b` 新增）；
  - `sql/05_command.sql`：`device_command` 表及重试/设备时间索引，幂等（`8dcee35` 新增）；
  - `sql/06_contract.sql`：新增 `command:query` 权限并给 operator 补授，幂等（`5d59e68` 新增）；
  - `sql/07_dedup_event_time.sql`：`device_data.event_time DATETIME(3)` 列 + 唯一键 `(device_id,point_key,event_time)`，存量 NULL 用 `1970-01-01 + id 秒` 回填保证互异后置 NOT NULL，幂等（`9500902` 新增）；
  - `sql/08_device_status_history.sql`：`device_status_history` 表（online 翻转历史）与 `(device_id,changed_at)` 索引，幂等（`b622f25` 新增）；
  - `sql/09_dead_letter.sql`：`device_data_dead_letter` 表（唯一键同 device_data 幂等键、status/replay_count）、`deadletter:view`/`deadletter:replay` 权限种子，幂等（`b5fa2b3` 新增）。
- 已有旧库升级：至少需执行 `sql/04_device_status.sql`、`05_command.sql`、`06_contract.sql`、`07_dedup_event_time.sql`、`08_device_status_history.sql`、`09_dead_letter.sql`（若尚无安全表还需 `sql/03_security.sql`）；所有脚本可重复执行。权限总数现为 **32**（29 + command:query + deadletter:view + deadletter:replay），admin 全量。

## 4. 仓库信息：URL/分支/commit/未提交改动

### 4.1 最新提交状态（2026-12-23 文档更新时核对）
- 当前分支 `main`，跟踪 `origin/main`；最新已同步的代码提交 `c8bf315`（`新增实时看板 WebSocket 后端推送，含订阅过滤、双鉴权、背压保护与容器超时/停机清理`，2026-12-23 13:31:37 +0800，31 files +2743/-4）。
- 与 `origin/main` 同步：`git rev-list --left-right --count origin/main...HEAD` 为 `0 0`；`git status -sb` 显示 `## main...origin/main` 且工作区干净（本次文档修改前）。
- 推送记录：`b5fa2b3..c8bf315  main -> main`（本轮 SSH 443 连续两次被代理断开，改清代理 HTTPS 成功，见 2.13）。
- 本次仅更新本交接文档会形成新的文档提交；提交推送后以 `git log -2 --oneline` 为准。
- 最近 10 次提交（新→旧；详细信息见 4.12–4.19 与 4.6–4.11）：
  - `c8bf315` 2026-12-23 13:31:37 +0800 `新增实时看板 WebSocket 后端推送，含订阅过滤、双鉴权、背压保护与容器超时/停机清理`（31 files, +2743/-4）
  - `b5fa2b3` 2026-12-22 20:12:24 +0800 `新增死信重放与管理接口，死信存储改为 MySQL 表`（20 files, +1437/-65）
  - `bc0093c` 2026-12-22 17:13:46 +0800 `fix: 原子化设备状态翻转并统一测试时区，修复 CI 历史重复与漏记`（2 files, +44/-21）
  - `b622f25` 2026-12-22 14:52:41 +0800 `feat: 完善设备状态历史与指令控制面`（20 files, +771/-17）
  - `cd7349c` 2026-12-22 13:57:18 +0800 `refactor: DeadLetterStore 接口抽象与失败域隔离`（7 files, +225/-24）
  - `9500902` 2026-12-22 12:52:30 +0800 `feat: 入库幂等去重 - eventTime 方案`（14 files, +280/-12）
  - `3812d4c` 2026-12-21 23:05:01 +0800 `feat: 数据面入库校验与MQTT首次连接重试`（10 files, +264/-4）
  - `5d59e68` 2026-12-21 12:55:04 +0800 `feat: 契约冻结 - 统一响应/全列表分页/OpenAPI/指令查询权限拆分`（27 files, +547/-43）
  - `beb8b64` 2026-12-21 10:37:44 +0800 `更新迁移交接文档至最新状态`（1 file, +524/-340）
  - `8dcee35` 2026-12-20 18:08:21 +0800 `新增控制指令生命周期：设备 ACK、超时重试与执行状态查询`（33 files, +2451/-148）
- 本轮推送记录（新→旧）：`b5fa2b3..c8bf315`、`bc0093c..b5fa2b3`、`b622f25..bc0093c`、`cd7349c..b622f25`、`9500902..cd7349c`、`3812d4c..9500902`、`5d59e68..3812d4c`、`beb8b64..5d59e68`（均 main -> main）。
- 历史推送记录（2026-12-21 及更早）：`54cf1af..8dcee35`、`f54bacd..<CI 文档提交> main -> main`、`09a2153..f54bacd`、`726ea02..09a2153`、`d282b79..726ea02`、`02fc348..d282b79`、`ebc09ea..02fc348`。
- 工作区状态：已跟踪文件仅本次文档修改，无未跟踪敏感文件；`MIGRATION_HANDOFF_v1.md` 已纳入 Git 跟踪。
- 更早历史提交（保留）：`b1f3426`/`f54bacd` `更新迁移交接文档至最新状态`、`fe3f0f3` `新增 GitHub Actions CI`、`09a2153` `更新迁移交接文档至最新状态`、`a003481` `新增 Testcontainers 测试基础设施`、`726ea02` `更新迁移交接文档至最新状态`、`d282b79` `新增迁移交接文档`、`02fc348` `新增入库质量检查`、`ebc09ea` `新增控制值范围与任务覆盖校验`、`76a21f8` `支持按设备点位路由控制指令`、`cff55aa` `新增设备点位任务管理与点位过滤查询`、`a8c4b60` `使用命名卷持久化 MySQL 数据`、`12aa5f4` `支持点位标识入库与多设备数据订阅`、`0e22177` `整理驱动与平台代码`、`f32dd19` `重构驱动侧配置加载与多任务采集调度`、`47ee402` `添加采集配置快照接口`。

### 4.2 `02fc348` 提交内容（原工作区改动，已提交）
提交统计：`17 files changed, 961 insertions(+), 32 deletions(-)`。

已修改跟踪文件：
```text
README.md
iot-platform/src/main/java/org/lhy/iotplatform/DataSubscriber.java
iot-platform/src/main/java/org/lhy/iotplatform/service/DeviceDataService.java
iot-platform/src/main/java/org/lhy/iotplatform/service/impl/DeviceDataServiceImpl.java
iot-platform/src/main/java/org/lhy/iotplatform/service/impl/DeviceManagementServiceImpl.java
iot-platform/src/main/resources/application.example.yaml
```

新增文件：
```text
iot-platform/src/main/java/org/lhy/iotplatform/config/IngestQualityProperties.java
iot-platform/src/main/java/org/lhy/iotplatform/event/DeviceConfigChangedEvent.java
iot-platform/src/main/java/org/lhy/iotplatform/ingest/IngestDeviceRegistry.java
iot-platform/src/main/java/org/lhy/iotplatform/ingest/IngestMessageValidator.java
iot-platform/src/main/java/org/lhy/iotplatform/ingest/IngestQualityMonitor.java
iot-platform/src/main/java/org/lhy/iotplatform/ingest/IngestRejectionReason.java
iot-platform/src/main/java/org/lhy/iotplatform/ingest/IngestValidationResult.java
iot-platform/src/test/java/org/lhy/iotplatform/DataSubscriberTest.java
iot-platform/src/test/java/org/lhy/iotplatform/ingest/IngestDeviceRegistryTest.java
iot-platform/src/test/java/org/lhy/iotplatform/ingest/IngestMessageValidatorTest.java
iot-platform/src/test/java/org/lhy/iotplatform/ingest/IngestQualityMonitorTest.java
```

其他确认：
- `git ls-files .env iot-platform/src/main/resources/application.yaml modbus-driver/src/main/resources/application.yaml iot-code.jpg iot-platform/data/dead-letter` 输出为空，均未被 Git 跟踪。
- `git check-ignore -v` 确认 `.env` 命中 `.gitignore:14`，`iot-platform/src/main/resources/application.yaml` 命中 `.gitignore:10`。
- 本地 `iot-platform/src/main/resources/application.yaml` 与 `modbus-driver/src/main/resources/application.yaml` 存在且被忽略；未复制或打印其内容。
- 现有构建产物：
  - `iot-platform/target/iot-platform-0.0.1-SNAPSHOT.jar`：约 29 MB，时间 `Dec 16 14:51`；
  - `modbus-driver/target/modbus-driver-0.0.1-SNAPSHOT.jar`：约 17 MB，时间 `Dec 15 15:42`。
- 当前阶段没有修改 `sql/`，也没有修改 `modbus-driver/`。

### 4.3 `d282b79` 提交内容（交接文档，已提交并推送）
提交统计：`1 file changed, 708 insertions(+)`。
新增文件：
```text
MIGRATION_HANDOFF_v1.md
```
其他确认：
- 该提交只包含交接文档，未修改任何代码、配置、测试或 `sql/`。
- 暂存时 Git 提示 `warning: in the working copy of 'MIGRATION_HANDOFF_v1.md', LF will be replaced by CRLF the next time Git touches it`（Windows 换行转换提示，不影响内容）。
- 提交后再次确认 `.env`、本地 `application.yaml`、`iot-code.jpg`、`data/dead-letter` 均未被 Git 跟踪。

### 4.4 `a003481` 提交内容（Testcontainers 测试基础设施，已提交）
提交统计：`9 files changed, 283 insertions(+), 8 deletions(-)`。

已修改跟踪文件：
```text
README.md
iot-platform/pom.xml
iot-platform/src/test/java/org/lhy/iotplatform/IotPlatformApplicationTests.java
modbus-driver/pom.xml
modbus-driver/src/test/java/org/lhy/modbusdriver/ModbusDriverApplicationTests.java
```

新增文件：
```text
iot-platform/src/test/java/org/lhy/iotplatform/support/AbstractIntegrationTest.java
iot-platform/src/test/resources/application-test.yaml
modbus-driver/src/test/java/org/lhy/modbusdriver/support/AbstractIntegrationTest.java
modbus-driver/src/test/resources/application-test.yaml
```

其他确认：
- 该提交未包含生产代码、`sql/`、`docker-compose.yaml`、`.env`、本地 `application.yaml`、`iot-code.jpg`、死信目录等；
- 提交前确认 `application-test.yaml` 未被 `.gitignore` 忽略（`.gitignore` 只忽略 `**/application.yaml`、`**/application.yml`，不匹配 `application-test.yaml`）；
- 暂存按 9 个路径精确 `git add`，其余未跟踪文件未纳入；
- 此前 `726ea02` 为“更新迁移交接文档至最新状态”提交，只修改本文件。

### 4.5 `fe3f0f3` 提交内容（GitHub Actions CI，已提交）
提交统计：`2 files changed, 50 insertions(+), 2 deletions(-)`。

新增文件：
```text
.github/workflows/ci.yml
```

已修改跟踪文件：
```text
README.md
```

其他确认：
- 该提交未包含生产代码、`pom.xml`、`sql/`、`docker-compose.yaml`、`.env`、本地 `application.yaml`、`iot-code.jpg`、死信目录等；
- `git check-ignore -v .github/workflows/ci.yml` 无输出，确认未被 `.gitignore` 忽略；
- `ci.yml` 本地用 SnakeYAML 2.2 解析通过（`YAML_OK`，顶层 keys `name/on/permissions/concurrency/jobs`，jobs=`[test]`，matrix=`{module=[iot-platform, modbus-driver]}`，steps=4）。

### 4.6 提交 `bc95e51`：升级 Java 版本至 21（2026-12-17 19:46:24 +0800）
- 变更文件（4 files, +6/-6）：`.github/workflows/ci.yml`、`README.md`、`iot-platform/pom.xml`、`modbus-driver/pom.xml`。
- 内容：两个 `pom.xml` 的 `<java.version>` 由 `17` 改为 `21`；CI `setup-java` 的 `java-version` 由 `'17'` 改为 `'21'`；README 环境要求同步为 Java 21。
- 推送后 GitHub Actions run `50045420440` 成功（耗时约 57 秒）。

### 4.7 提交 `f6baf1d`：CI 忽略纯 Markdown 变更（2026-12-17 18:55:35 +0800）
- 变更文件（1 file, +4）：`.github/workflows/ci.yml`。
- 内容：在 `on.push.paths-ignore` 与 `on.pull_request.paths-ignore` 中加入 `'**.md'`，纯 Markdown 文档变更（如交接文档更新）不触发 CI；代码/配置变更仍触发。
- GitHub Actions run `50036470523` 成功（耗时约 1 分 05 秒）。

### 4.8 提交 `27dafad`：安全模块（2026-12-18 12:22:30 +0800，68 files, +2847/-31）
- 新增 `sql/03_security.sql`；`iot-platform` 新增 `security`、`audit`、`annotation` 包（TokenService、AuthFilter、PermissionInterceptor、AuthService/AuthController、User/Role/Permission 管理、OperateLogAspect、AuditLogAsyncWriter、AuditAsyncConfig 等），`application.example.yaml` 增加 `iot.security`、`iot.audit` 配置；README 同步。
- 关键行为：Redis 不透明 Token（`token:{token}`、`user:tokens:{userId}`，滑动 TTL 7200s，权限缓存 `perm:user:{userId}` TTL 1800s）；`AuthFilter` 仅放行 `POST /api/auth/login` 与 `GET /api/collector/config`，缺失/无效 Token 返回 401，Redis `DataAccessException` 返回 503；`@RequirePerm` 权限不足 403；登录/改密 BCrypt，改密/禁用/角色权限变更吊销 token 并清理权限缓存；`@OperateLog` AOP 异步入库 `sys_operate_log`（`log_id` 唯一幂等，参数/结果截断 4000、错误截断 1000）；`GET /api/audit/logs` 分页查询；403 与登录失败不记录审计。
- 测试：新增 `SecurityIntegrationTest` 6 个用例；GitHub Actions run `50224231357` 成功（约 1 分 25 秒）。

### 4.9 提交 `2c3c04b`：设备在线状态检测（2026-12-18 15:08:38 +0800，38 files, +2303/-46）
- 新增 `sql/04_device_status.sql`、platform `status` 包（`DataSubscriber` 扩展 4 个订阅主题、`DeviceStatusIngestor`、`DeviceStatusServiceImpl` 等）、driver `DeviceHealthTracker`/`HeartbeatPublisher` 及 `MqttGateway` 保留在线状态/遗嘱/优雅关闭；`application.example.yaml` 增加 `iot.device-status`。
- 关键行为：driver 每 10s 发布 `device/{deviceId}/heartbeat`；连接/重连时 retained `collector/{collectorId}/status` 为 `ONLINE/CONNECTED`，LWT 为 `OFFLINE/LWT`，优雅关闭为 `OFFLINE/SHUTDOWN`；platform 单线程批量合并心跳并经条件 SQL 更新在线/可达/最后采集成功时间，采集器离线按其 `collector_status.status_time` 时间序处理并下线归属设备；离线原因 `HEARTBEAT_TIMEOUT/LWT/SHUTDOWN/COLLECTOR_OFFLINE/DISABLED`；禁用立即离线，重新启用需等待禁用后新心跳；未知/禁用设备心跳与陈旧采集器状态被忽略；默认心跳阈值 30000ms、扫描间隔 5000ms。
- 测试：新增 `DeviceStatusIntegrationTest` 3 个用例、`DeviceStatusIngestorTest` 4 个用例等；GitHub Actions run `50245671157` 失败（JVM UTC 时区导致时间参数错位），由 `54cf1af` 修复。

### 4.10 提交 `54cf1af`：修复设备状态时间参数时区不一致（2026-12-18 16:44:44 +0800，1 file, +1/-1）
- 变更：`iot-platform/.../status/DeviceStatusServiceImpl.java` 的 `toTimestamp` 由 `Timestamp.valueOf(value)` 改为 `value == null ? null : Timestamp.from(value.atZone(ZONE).toInstant())`（`ZONE = ZoneId.of("Asia/Shanghai")`），保证 UTC 运行环境与 Asia/Shanghai 数据库会话下 `TIMESTAMP` 参数一致。
- GitHub Actions run `50259574756` 成功（约 1 分 19 秒）。

### 4.11 提交 `8dcee35`：控制指令生命周期（2026-12-20 18:08:21 +0800，33 files, +2451/-148）
- 新增 `sql/05_command.sql`；platform 新增 `command` 包（`ControlController` → `POST /api/devices/{deviceId}/points/{pointKey}/control` 返回 202、`CommandController` → `GET /api/commands/{commandId}`、`DeviceCommandService/Impl`、`CommandPublisher`、`CommandAckIngestor`、`DeviceCommand` 实体与 Mapper、DTO、`CommandProperties`）；`DataSubscriber` 扩展 `commandAckTopic`；driver 新增 `CommandHandler`、`CommandAck` DTO、`MqttGateway` 订阅 `device/+/cmd` 并在单线程 `command-handler` 处理、发布 ACK。
- 关键行为：指令预插 `device_command` 状态 `SENT` 后发布 MQTT；平台定时扫描到期重试（CAS `attempt+1`）或达最大次数标记 `TIMEOUT/ACK_TIMEOUT`；ACK 经有界队列与单线程消费，`SUCCESS` 终态、可重试 `FAILED` 保持 `SENT` 重试、不可重试或达最大次数 `FAILED`；`TIMEOUT` 后匹配 attempt 的迟到 ACK 覆盖实际结果并标记 `late_ack=1`、保留 `timeout_at`；driver 对成功和确定性永久失败（`COMMAND_EXPIRED`、`POINT_NOT_FOUND`、`POINT_READONLY`、`INVALID_VALUE`）按 `commandId` 去重缓存（默认 TTL 120000ms、上限 4096），可重试错误（`DEVICE_UNREACHABLE`、`CHANNEL_BUSY`、`MODBUS_IO_ERROR`）不缓存。
- 测试：platform 60 个、driver 34 个，合计 94 个测试全部通过；UTC 时区专项 `DeviceCommandIntegrationTest` 6/6 通过；GitHub Actions run `50611480374` 成功（约 1 分 29 秒）。

### 4.12 提交 `5d59e68`：契约冻结（2026-12-21 12:55:04 +0800，27 files, +547/-43）
- 新增 `sql/06_contract.sql`、`config/GlobalResponseAdvice`、`config/OpenApiConfig`、`dto/ApiResponse`、`dto/security/PageRequest`（PageResult 同期引入）；7 个管理控制器列表接口改分页；`AuthFilter` 白名单加文档端点；`CommandController` 查询权限改 `command:query`；`pom.xml` 加 springdoc 2.6.0。
- 新增 `ApiContractTest`（3）、`OpenApiContractTest`（1）；`SecurityIntegrationTest` 等随契约调整。
- CI run `50731418062` **failure**：驱动 `MqttGatewayIntegrationTest`/`ModbusDriverApplicationTests` 上下文启动报 `MqttException: Connection lost`（`EOFException`），EMQX 容器端口已监听但协议栈未就绪；由 `3812d4c` 首次连接重试修复，平台侧测试本身通过。

### 4.13 提交 `3812d4c`：数据面入库校验与 MQTT 首次连接重试（2026-12-21 23:05:01 +0800，10 files, +264/-4）
- 平台：`IngestMessageValidator` 增加 value 非空/有限数校验，`IngestRejectionReason` 新增 `VALUE_MISSING`/`VALUE_NOT_FINITE`（共 10 项）；`DeviceDataDto` 调整；`IngestMessageValidatorTest` 6→12。
- 驱动：`MqttGateway` 首次连接指数退避重试（默认 5 次、500ms→5s 封顶，每次重建客户端），`MqttProperties` 新增 `connectRetryBaseDelayMs/connectRetryMaxDelayMs`；`MqttGatewayTest` 2→7；测试 yaml 同步。
- CI run `50830060947` success。

### 4.14 提交 `9500902`：入库幂等去重 eventTime 方案（2026-12-22 12:52:30 +0800，14 files, +280/-12）
- 新增 `sql/07_dedup_event_time.sql`（加列→id 派生回填→NOT NULL→唯一键，幂等）；`DeviceData` 实体/`DeviceDataDto` 增 `eventTime`；`DeviceDataMapper` 批量/单条 `INSERT ... ON DUPLICATE KEY UPDATE id=id`；`DeviceDataServiceImpl` 改用幂等写入；`IngestMessageValidator` 解析 eventTime（缺失/非法回退接收时间）。
- 驱动 `CollectorTaskExecutor`/`MqttGateway` 上报采集时刻 eventTime（重投不变）。
- 新增 `DeviceDataDedupIntegrationTest`（3）；CI run `50975859650` success。

### 4.15 提交 `cd7349c`：DeadLetterStore 接口抽象与失败域隔离（2026-12-22 13:57:18 +0800，7 files, +225/-24）
- `DeadLetterWriter` 重命名重构为 `JsonlDeadLetterStore`（R056）；新增 `DeadLetterStore` 接口、`DeadLetterRecord`、`DeadLetterErrorType`；`DeviceDataServiceImpl` 面向接口写死信。
- 新增 `JsonlDeadLetterStoreTest`（3）；CI run `50985641700` success。

### 4.16 提交 `b622f25`：设备状态历史与指令控制面（2026-12-22 14:52:41 +0800，20 files, +771/-17）
- 新增 `sql/08_device_status_history.sql`、`DeviceStatusHistory` 实体/Mapper、`OfflinePolicy`；`DeviceController` 增状态历史分页查询；`CommandController` 增列表/取消/重试；`CommandProperties.offlinePolicy=lenient`；`DeviceStatusIngestor`/`CommandAckIngestor` 队列丢弃计数监控；CI actions 升级 v5。
- 新增 `CommandManagementIntegrationTest`（5）、`DeviceStatusHistoryIntegrationTest`（2）。
- CI run `50994532424` **failure**：`DeviceStatusHistoryIntegrationTest` 2 项断言失败（历史重复 Expected size 1 but was 3；分页 expected 3 but was 2），根因 UTC 时区错位 + 先查后改并发窗口；由 `bc0093c` 修复。

### 4.17 提交 `bc0093c`：原子化设备状态翻转并统一测试时区（2026-12-22 17:13:46 +0800，2 files, +44/-21）
- `DeviceStatusServiceImpl`：目标查询 `ORDER BY device_id FOR UPDATE` 行锁；离线/超时逐行条件 UPDATE，仅 `updated>0` 才写历史；`applyHeartbeats/markDisabled/markHeartbeatTimeouts` 加事务异常回滚。
- `DeviceStatusHistoryIntegrationTest` 时间统一 `Asia/Shanghai` 并避开扫描窗口；UTC 复跑 2/2 通过。
- CI run `51019717256` success（约 1m43s）。

### 4.18 提交 `b5fa2b3`：死信重放与管理接口、死信 MySQL 化（2026-12-22 20:12:24 +0800，20 files, +1437/-65）
- 新增 `sql/09_dead_letter.sql`、`DeviceDataDeadLetter` 实体/Mapper、`MysqlDeadLetterStore`（@Primary，写表失败降级 JSONL）、`DeadLetterProperties`、`IngestErrorClassifier`、`DeadLetterService(Impl)`、`DeadLetterController`、4 个死信 DTO；`AuditModule.DEAD_LETTER`；权限 `deadletter:view/replay`（admin 32 项）。
- 防循环：唯一键 UPSERT 不改写 status/replay_count、重放独立事务不进内存队列、失败只累加 replay_count、达 `max-replay-attempts=5` 转 ABANDONED 后 409；重放前条件更新原子抢额度。
- 新增 `DeadLetterReplayIntegrationTest`（10）、`MysqlDeadLetterStoreTest`（6）；CI run `51054363616` success（约 1m46s）。
- **自本提交起提交信息不加 Conventional 前缀**（用户约定）。

### 4.19 提交 `c8bf315`：实时看板 WebSocket 后端推送（2026-12-23 13:31:37 +0800，31 files, +2743/-4）
- 新增 `config/WebSocketProperties`、`config/WebSocketConfig`（含 `LenientServerContainerFactoryBean`、始终注册的推送线程池）、`ws/` 包 9 类、`dto/dashboard/` 2 个 payload、`event/` 3 个领域事件；`pom.xml` 加 starter-websocket；`AuthFilter` 放行 WS 握手路径；三处业务服务加事件发布；README 与示例 yaml 同步。
- 含 B 方案加固：容器空闲超时 120s/文本缓冲 8KB、`@PreDestroy` 停机关闭全部会话（1001）、Origin 默认仅同源、`SessionLimitExceededException` 显式捕获。
- 测试：ws 单元 51 + `WebSocketConfigTest` 7 + `DashboardWebSocketIntegrationTest` 11；平台合计 168。
- 推送：SSH 443 两次被断开后清代理 HTTPS 成功（`b5fa2b3..c8bf315`）；CI run `51257098561` success（platform 1m38s 168/168、driver 51s 40/40）。

## 5. 关键文件、目录、入口、配置

### 5.1 项目结构
```text
C:\Users\29307\Desktop\iot-project\
├── .env                    # 本地环境变量，Git 忽略，内容未读取
├── .env.example            # MYSQL_ROOT_PASSWORD=123456
├── .github/workflows/ci.yml
├── .gitignore
├── README.md               # 当前能力/接口/配置/限制/路线图（c8bf315 已同步实时看板 WebSocket）
├── MIGRATION_HANDOFF_v1.md # 本交接文档
├── docker-compose.yaml     # emqx / mysql / redis(6380) / modbus-sim
├── sql/
│   ├── schema.sql          # 建库 + device_data
│   ├── 02_device_task.sql  # device / device_point / collection_task + 种子数据
│   ├── 03_security.sql     # 用户/角色/权限/操作日志 + RBAC 种子（29 权限）
│   ├── 04_device_status.sql# 设备在线/采集健康字段与 collector_status
│   ├── 05_command.sql      # device_command 指令生命周期表
│   ├── 06_contract.sql     # command:query 权限拆分（5d59e68）
│   ├── 07_dedup_event_time.sql # device_data.event_time + 幂等唯一键（9500902）
│   ├── 08_device_status_history.sql # device_status_history 翻转历史（b622f25）
│   └── 09_dead_letter.sql  # device_data_dead_letter + deadletter 权限（b5fa2b3）
├── iot-platform/
│   ├── pom.xml             # + springdoc 2.6.0、starter-websocket
│   ├── src/main/java/org/lhy/iotplatform/
│   │   ├── DataSubscriber.java / IotPlatformApplication.java
│   │   ├── annotation/     # @RequirePerm、@OperateLog
│   │   ├── audit/          # OperateLogAspect、AuditLogAsyncWriter、AuditLogDTO、AuditModule（+DEAD_LETTER）
│   │   ├── command/        # CommandPublisher、CommandAckIngestor
│   │   ├── config/         # Ingest/Quality/Mqtt/DeviceStatus/Command/OfflinePolicy/DeadLetter/WebSocket/
│   │   │                   # Security/AuditAsync/MybatisPlus/GlobalResponseAdvice/OpenApiConfig
│   │   ├── controller/     # Auth/User/Role/Permission/AuditLog/Device/Point/Task/CollectorConfig/Data/
│   │   │                   # Control/Command/DeadLetter
│   │   ├── convert/ entity/ mapper/ service/ exception/
│   │   ├── dto/            # ApiResponse/ApiError/DeviceDataDto + collector/command/control/dashboard/
│   │   │                   # deadletter/management/security（PageRequest/PageResult）/status
│   │   ├── deadletter/     # DeadLetterStore、DeadLetterRecord、DeadLetterErrorType、
│   │   │                   # JsonlDeadLetterStore、MysqlDeadLetterStore（@Primary）
│   │   ├── event/          # DeviceConfigChangedEvent、RealtimeDataEvent、DeviceStatusChangedEvent、
│   │   │                   # CommandStatusChangedEvent
│   │   ├── ingest/         # 质量校验/注册表/监控 + IngestErrorClassifier
│   │   ├── security/       # TokenService、AuthFilter（白名单+WS+文档）、PermissionInterceptor 等
│   │   ├── status/         # DeviceStatusIngestor
│   │   ├── validation/     # PointValueValidator、TaskCoverageValidator
│   │   └── ws/             # DashboardTopic/Message/ClientFrame/Session/SessionRegistry/
│   │                       # HandshakeInterceptor/PushService/EventListener/WebSocketHandler
│   ├── src/main/resources/application.example.yaml
│   ├── src/main/resources/application.yaml   # 本地配置，Git 忽略
│   └── src/test/...        # 28 个测试类（168 用例）+ support/AbstractIntegrationTest + application-test.yaml
└── modbus-driver/
    ├── pom.xml
    ├── src/main/java/org/lhy/modbusdriver/
    │   ├── CollectorRuntime.java / ModbusDriverApplication.java / ModbusTest.java
    │   ├── collector/      # ConfigLoader、TaskScheduler/Executor、ConnectionManager、TaskRegistry、
    │   │                   # PointDecoder/Encoder、CommandHandler、DeviceHealthTracker、HeartbeatPublisher、
    │   │                   # MqttGateway（首次连接重试 + eventTime 上报）
    │   ├── config/         # CollectorProperties、MqttProperties（+connect-retry）、RestClientConfig
    │   └── dto/            # collector/CollectorConfigResponse、command/PointControlCommand、command/CommandAck
    ├── src/main/resources/application.example.yaml / application.yaml（后者 Git 忽略）
    └── src/test/...        # 9 个测试类（40 用例）+ support/AbstractIntegrationTest + application-test.yaml
```

### 5.2 平台侧关键类
- `org.lhy.iotplatform.IotPlatformApplication`
  - 注解：`@SpringBootApplication`、`@EnableScheduling`、`@ConfigurationPropertiesScan`。
- `org.lhy.iotplatform.DataSubscriber`
  - 历史细节（最新见上方 4 主题描述）：实现 `CommandLineRunner`，MQTT 订阅端 `cleanSession=false`、`automaticReconnect=true`；启动时曾取消旧固定订阅 `device/sim-01/data`。
- `org.lhy.iotplatform.DataSubscriber`（最新版，`2c3c04b`/`8dcee35` 扩展）
  - 订阅 4 个主题（QoS 1）：`dataTopic`（`device/+/data`）、`heartbeatTopic`（`device/+/heartbeat`）、`collectorStatusTopic`（`collector/+/status`）、`commandAckTopic`（`device/+/cmd/ack`）。
  - 静态提取校验：`extractDeviceId`（`device/{id}/data`）、`extractHeartbeatDeviceId`（`device/{id}/heartbeat`）、`extractCollectorId`（`collector/{id}/status`）、`extractCommandAckDeviceId`（`device/{id}/cmd/ack`），主题不匹配或不含目标段返回 `null`。
  - 回调分别路由到 `DeviceDataService.onMessage`、`DeviceStatusIngestor.onHeartbeat/onCollectorStatus`、`CommandAckIngestor.onAck`；`@PreDestroy shutdown()` 断开并关闭 MQTT client。
- 模块：安全/审计（`27dafad`）
  - `security/TokenService`：Redis key `token:{token}`、`user:tokens:{userId}`、`perm:user:{userId}`；Token 为 32 位十六进制 UUID；访问时滑动续期 `token-ttl-seconds`（默认 7200s）；`getPermKeys` 缓存权限并以 `perm-cache-ttl-seconds`（默认 1800s）过期；`removeToken`、`kickOutAll`（删用户全部 token、token 集合与权限缓存）、`evictPermCache(s)`。
  - `security/AuthFilter`：`FilterRegistrationBean` 注册到 `/*`、order 1、仅 `DispatcherType.REQUEST`；白名单四类（`5d59e68`/`c8bf315` 扩展）：`POST /api/auth/login`、`GET /api/collector/config`、`GET {iot.websocket.path}`（WS 握手，浏览器不能带自定义头，鉴权由握手拦截器/首帧 auth 完成）、GET 文档端点（`/v3/api-docs`、`/swagger-ui`、`/webjars` 前缀）；解析 `Authorization: Bearer <token>`（兼容裸 token）；缺失/无效 token 返回 401；Redis `DataAccessException` 返回 503；解析成功后把 `AuthAttributes`（userId/username/permKeys 等）写入请求属性。
  - `security/PermissionInterceptor` + `@RequirePerm`：拦截器注册 `/**`，方法/类未标注解直接放行，否则校验权限集合，不足返回 403 “权限不足，禁止访问”。
  - `security/SecurityConfig`：注册上述过滤器/拦截器 + `BCryptPasswordEncoder`。
  - `AuthServiceImpl`/`AuthController`：登录校验 BCrypt，失败 401 “用户名或密码错误”，禁用 403 “账号已被禁用”；`GET /api/auth/me` 返回用户与 `permList`；改密校验确认密码、新旧不同、旧密码匹配，更新 BCrypt 后 `kickOutAll` 使旧 Token 全部失效；RBAC 管理变更（用户禁用、角色/权限分配、权限修改）按实现吊销 token 与清缓存。
  - `audit/OperateLogAspect`：`@Around("@annotation(...OperateLog)")`，为每次请求生成 `logId`（UUID），采集 URI/方法/转发头/IP/用户、请求参数与响应结果（各截断 4000）、异常信息（截断 1000）、耗时、成功标记，交给异步 writer。
  - `audit/AuditLogAsyncWriter`：`auditLogExecutor` 线程池写入 `sys_operate_log`，`DuplicateKeyException` 按 `log_id` 唯一键幂等忽略；`config/AuditAsyncConfig` 默认 core 2、max 8、queue 200、`CallerRunsPolicy`、关闭 await 10s。
  - 403（权限拦截）与登录失败不记入操作审计；写操作控制器方法（登录/改密、用户/角色/权限管理、设备/点位/任务写操作、控制指令下发）标注 `@OperateLog`。
- 模块：设备在线状态（`2c3c04b` + `54cf1af` 时区修复；`b622f25`/`bc0093c` 演进见下方控制面收敛）
  - `status/DeviceStatusIngestor`：`ZONE=Asia/Shanghai`；校验心跳 `deviceId` 与主题一致、`collectorId` 非空、`timestamp>0`；`pendingHeartbeats` 按设备合并仅保留最新心跳，再有界 `ArrayBlockingQueue`（容量默认 10000）作为消费信号；心跳满时丢弃该信号并移除待处理设备，WARN 10s 节流；采集器状态事件校验主题采集器 ID 等字段；单线程 `device-status-consumer` 批量（默认 200）消费并调用 `DeviceStatusService`，`stop()` join 2000ms。
  - `service/impl/DeviceStatusServiceImpl`：`ZONE=Asia/Shanghai`；`toTimestamp` 用 `Timestamp.from(value.atZone(ZONE).toInstant())`；SQL 批量条件更新：
    - 心跳：`online=1, reachable=?, last_collect_success_at=?, last_heartbeat_at=received, collector_id=?, offline_reason=NULL`，条件 `device_id=? AND enabled=1 AND (offline_at IS NULL OR offline_at<=received) AND (last_heartbeat_at IS NULL OR last_heartbeat_at<=received)`；
    - 采集器离线：按 `collector_id` 与 `last_heartbeat_at<=received` 批量下线并更新 `offline_at/offline_reason`；
    - 禁用：`markDisabled` 立即离线（`DISABLED`）；超时扫描：`@Scheduled(fixedDelayString="${iot.device-status.check-interval-ms:5000}")`，默认阈值 `heartbeat-timeout-ms=30000`，超时设备置离线 `HEARTBEAT_TIMEOUT`。
    - 采集器状态：`collector_status` 主键 `collector_id`，事件 `statusTimestamp < existing.statusTime` 视为陈旧丢弃；`OFFLINE` 仅保留 `LWT/SHUTDOWN`，其他归 `COLLECTOR_OFFLINE`；`ONLINE` 空原因归 `CONNECTED`；在线不覆盖设备状态为在线，只记录采集器状态；设备更新接口不覆盖在线状态字段；未知/禁用/已删除设备心跳忽略；重新启用后需等待禁用 `offline_at` 之后的新心跳才可上线。
  - `status/DeviceStatusIngestor` 与 `DeviceStatusService` 之外，`Device` 实体新增 `online/reachable/lastHeartbeatAt/lastCollectSuccessAt/offlineAt/offlineReason/collectorId`，`CollectorStatus` 实体对应 `collector_status`。
- 模块：控制指令生命周期（`8dcee35`；`b622f25` 管理面扩展见下方控制面收敛）
  - `controller/ControlController`：`POST /api/devices/{deviceId}/points/{pointKey}/control`，`@RequirePerm("control:execute")`，`@OperateLog(module=AuditModule.CONTROL, action="下发控制指令")`，响应 202 `PointControlResponse(commandId, deviceId, pointKey, value, status, attempt, topic)`。
  - `service/impl/DeviceCommandServiceImpl.sendCommand`：校验设备存在且启用、点位存在且启用、`writable=true`、任务覆盖、`PointValueValidator` 值校验、`commandPublisher.isConnected()`（未连接抛 503）；计算 `expiresAt = now + ackTimeoutMs * maxAttempts + 5000`（`EXPIRES_GRACE_MS`）；先插入 `device_command`（`command_id` 唯一，`status=SENT`，`attempt=1`，`max_attempts`，`next_retry_at`，`expires_at`）再发布 MQTT `device/{deviceId}/cmd`，payload `CommandMessage(commandId, pointKey, value, attempt, issuedAt, expiresAt)`；首次发布异常将 `next_retry_at=now` 留给扫描重试；返回 202。
  - `command/CommandPublisher`：`@PostConstruct` 连接 MQTT（clientId=`publisher-client-id-prefix + currentTimeMillis`，automaticReconnect），`publish(deviceId, CommandMessage)` QoS 1；`@PreDestroy shutdown`。
  - 重试扫描：`@Scheduled(fixedDelayString="${iot.command.scan-interval-ms:1000}") scanAndProcess()`；每批 `SCAN_BATCH_SIZE=100`；到期 `SENT` 记录通过 CAS 更新（`attempt=attempt+1`、`next_retry_at=now+ackTimeoutMs`）并重发；`attempt >= maxAttempts` 时 CAS 置 `TIMEOUT`、`error_code=ACK_TIMEOUT`、`error_message=在最大尝试次数内未收到设备执行回执`、写 `timeout_at`；初始发布失败记录 `next_retry_at=now` 后由扫描补发。
  - `command/CommandAckIngestor`：校验 `topicDeviceId` 与 payload `deviceId` 一致、`commandId` 长度 1..36、`status ∈ {SUCCESS, FAILED}`、`attempt>=1`、`timestamp>0` 等；有界队列默认 1000，满则丢弃并 10s 节流 WARN；单线程 `command-ack-consumer` 调用 `applyAck`；事件 `CommandAckEvent` 携带 `nowMillis()` 服务端接收时间。
  - `applyAck`（最多 3 次 CAS 重试）：按 commandId 读取当前记录并校验设备一致；`SENT` 下 `SUCCESS` 不校验 attempt，直接 CAS 置 `SUCCESS`、清空错误、写 `acked_at`；`SENT` + `FAILED` 要求 `event.attempt == currentAttempt`，retryable 且 `attempt < maxAttempts` 时只记录 `error_code/error_message` 并保持 `SENT` 等待到期重试，否则（`retryable=false` 或 `attempt>=maxAttempts`）CAS 置 `FAILED`、写 `acked_at`；`TIMEOUT` 下迟到 `SUCCESS` 不校验 attempt，迟到 `FAILED` 要求 `attempt == currentAttempt`，均覆盖为实际结果、置 `late_ack=1`、写 `acked_at`（保留 `timeout_at`）；终态重复 ACK、未知 commandId、设备不匹配、attempt 不匹配的失败 ACK 均忽略；`errorCode` 截断 64、`errorMessage` 截断 255。
  - `controller/CommandController`：`GET /api/commands/{commandId}`（`@RequirePerm("control:execute")`），不存在 404；返回 `CommandStatusResponse(commandId, deviceId, pointKey, value, status, attempt, maxAttempts, errorCode, errorMessage, lateAck, createdAt, lastSentAt, ackedAt, timeoutAt)`。
  - 配置 `CommandProperties`：`ackTimeoutMs=5000`、`maxAttempts=3`、`scanIntervalMs=1000`、`ackQueueCapacity=1000`；状态常量 `SENT/SUCCESS/FAILED/TIMEOUT`。
  - `DeviceCommand` 实体/Mapper 对应 `device_command`；`sql/05_command.sql` 含列 `command_id, device_id, point_key, command_value DECIMAL(30,10), status, attempt, max_attempts, next_retry_at, expires_at, last_sent_at, acked_at, timeout_at, late_ack, error_code, error_message, created_at, updated_at`，索引 `idx_device_command_retry`、`idx_device_command_device_created`。
- 入库质量包 `org.lhy.iotplatform.ingest`（以下 5.2 原有细节仍有效）：
  - `IngestDeviceRegistry`
    - 注入 `DeviceMapper`、`DevicePointMapper`、`IngestQualityProperties`。
    - 字段：`ConcurrentHashMap<String, NegativeEntry> negativeCache`、`volatile Snapshot snapshot = Snapshot.EMPTY`、`MAX_NEGATIVE_CACHE_SIZE = 10_000`。
    - `@PostConstruct init()` → `refresh()`。
    - `@Scheduled(fixedDelayString = "${iot.ingest.quality.refresh-interval-ms:30000}") refresh()`：
      - 查询全部 `device` 与 `device_point`，构造不可变 `Snapshot`（`Map.copyOf`），替换 `snapshot`，清空 `negativeCache`；
      - 快照内容变化时 INFO 日志：`入库质量注册表已更新 devices={} points={}`；
      - 异常时 WARN：`入库质量注册表刷新失败，保留旧快照: {}`，保留旧快照。
    - `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true) onDeviceConfigChanged(DeviceConfigChangedEvent event)` → `refresh()`。
    - `check(deviceId, pointKey)`：先查内存快照；设备禁用 → `DEVICE_DISABLED`；点位存在则启用返回 `Optional.empty()`，禁用返回 `POINT_DISABLED`；快照未命中 → `lookupOnMiss`。
    - `lookupOnMiss`：负缓存有效直接返回；过期移除；回源查设备/点位并给出 `UNKNOWN_DEVICE` / `DEVICE_DISABLED` / `UNKNOWN_POINT` / `POINT_DISABLED`；有效时调用 `refresh()` 并返回空；异常时 WARN 并返回 `REGISTRY_UNAVAILABLE`（不写负缓存）。
    - `negative(...)`：TTL > 0 时缓存；缓存达到 10,000 先整体清空再写入。
  - `IngestMessageValidator`（`3812d4c`/`9500902` 扩展）
    - 注入 `ObjectMapper`、`IngestDeviceRegistry`；`ZONE=Asia/Shanghai`。
    - `validate(String topicDeviceId, String json)` 顺序：
      1. `json == null || json.isBlank()` → `INVALID_JSON`；
      2. Jackson 解析异常或 `dto == null` → `INVALID_JSON`；
      3. `DeviceDataConvert.toEntity(dto)`（`pointKey` 缺失/空白回退 `value`，`pointKey` 在此处 `trim()`）；
      4. `deviceId` 为 `null` 或空 → `INVALID_DEVICE_ID`；
      5. `topicDeviceId == null || !deviceId.equals(topicDeviceId)` → `DEVICE_MISMATCH`；
      6. `metricValue == null` → `VALUE_MISSING`；`!Double.isFinite(metricValue)`（NaN/Infinity）→ `VALUE_NOT_FINITE`；
      7. `deviceRegistry.check(deviceId, pointKey)` 非空 → 转发对应拒绝原因；
      8. 通过后设置 `deviceId`、`receivedAt=LocalDateTime.now(ZONE)`、`eventTime=parseEventTime(dto.getEventTime(), now)`（ISO-8601 Instant 解析转上海时区；缺失/非法回退接收时间，保证 NOT NULL 且不拒收旧报文），返回 accepted。
    - 仍不校验数值范围/合理性（点位无 min/max 元数据，按 dataType 反算与“入库为工程值”语义冲突，暂后置）。
  - `IngestQualityMonitor`
    - `WARN_INTERVAL_MS = 60_000L`，`MAX_THROTTLE_KEYS = 10_000`。
    - `AtomicLong accepted`、`AtomicLongArray rejected`、`ConcurrentHashMap<String, ThrottleState> throttle`。
    - `recordAccepted()` 计数；`recordRejected(result)` 按原因计数并按 `reason.name() + '|' + deviceId + '|' + pointKey` 节流（`deviceId` 空白/`null` 时用 `topicDeviceId`），首次或间隔 ≥60s 输出 WARN 并携带 `suppressed` 后清零；否则累加 `suppressed`。
    - WARN 原文格式：`入库数据被拒绝 reason={} deviceId={} pointKey={} topicDeviceId={} value={} suppressed={}`。
    - `@Scheduled(fixedDelayString = "${iot.ingest.quality.summary-interval-ms:60000}") logSummary()`：输出区间增量 INFO，无增量不打印；格式 `入库质量汇总 accepted={} rejected={} details={}`，无拒绝时 `details=none`，否则类似 `UNKNOWN_POINT=2`。
  - `IngestRejectionReason` 枚举顺序（`3812d4c` 起 10 项）：
    `INVALID_JSON, INVALID_DEVICE_ID, DEVICE_MISMATCH, UNKNOWN_DEVICE, DEVICE_DISABLED, UNKNOWN_POINT, POINT_DISABLED, REGISTRY_UNAVAILABLE, VALUE_MISSING, VALUE_NOT_FINITE`。
  - `IngestValidationResult` record：
    `(DeviceData data, IngestRejectionReason reason, String topicDeviceId, String deviceId, String pointKey, Double metricValue)`；`accepted()` 判断 `data != null`；静态工厂 `accepted(...)`、`rejected(...)`。
- `org.lhy.iotplatform.service.DeviceDataService`
  - 接口签名已改为：`void onMessage(String topicDeviceId, String json);`。
  - 历史查询：`List<DeviceData> getRecentData(String deviceId, String pointKey, Instant from, Instant to, int limit)`。
- `org.lhy.iotplatform.service.impl.DeviceDataServiceImpl`（`9500902`/`cd7349c`/`b5fa2b3`/`c8bf315` 演进）
  - `onMessage(topicDeviceId, json)`：调用 `messageValidator.validate(...)`；拒绝 → `qualityMonitor.recordRejected(result)` 后直接 return；通过 → `qualityMonitor.recordAccepted()` 后 `enqueue(new BufferedData(result.data(), 0))`。
  - 原有 `parse(String json)` 与 `ObjectMapper` 依赖已从本类移除；JSON 解析迁移到 `IngestMessageValidator`。
  - `flush()`、批量入库、重试、死信逻辑：
    - `@Scheduled(fixedDelayString = "${iot.ingest.flush-interval-ms:500}")`；
    - `ConcurrentLinkedQueue<BufferedData>` + `queueLock` + `bufferSize`；
    - 队列容量默认 10000，超额时淘汰最旧数据并经 `deadLetterStore.write(DeadLetterRecord.of(..., QUEUE_OVERFLOW, ...))` 写死信；
    - `TransactionTemplate.executeWithoutResult` 包住 `baseMapper.insertIgnoreBatch(rows)`（`INSERT ... ON DUPLICATE KEY UPDATE id=id`，按 `(device_id,point_key,event_time)` 幂等，MQTT 重投不重复落库）；
    - 批量成功后 `publishEvent(new RealtimeDataEvent(rows))`（一次 flush 一条批量事件，供看板 AFTER_COMMIT 推送）；
    - 连接类异常由 `IngestErrorClassifier.isConnectionFailure` 判定（SQLState `08`、`SQLTransientConnectionException`、`SQLNonTransientConnectionException`、`SQLTimeoutException`、`SocketTimeoutException`、`ConnectException`），整批回队，指数退避 `retryBaseBackoffMs` 默认 1000 至 `retryMaxBackoffMs` 默认 30000，带 ±20% 抖动；
    - 数据类异常逐条 `insertIgnoreOne` 降级，失败记录重试次数累加，`attempts < recordMaxAttempts`（默认 3）回队，达到上限经 `deadLetterStore.write` 写死信（`IngestErrorClassifier.classify(e)` 分类）；逐条降级成功部分同样发布 `RealtimeDataEvent(succeeded)`；
    - `getRecentData` 按 `received_at` 倒序，`limit` 限制在 `1..500`，支持 `pointKey`、`from/to` 过滤。
- `org.lhy.iotplatform.service.impl.DeviceManagementServiceImpl`
  - 注入 `ApplicationEventPublisher`。
  - 新增 `publishConfigChanged()`：`eventPublisher.publishEvent(new DeviceConfigChangedEvent())`。
  - 在事务方法 `createDevice`、`updateDevice`、`deleteDevice`、`createPoint`、`updatePoint`、`deletePoint` 成功路径调用；`createTask`、`updateTask`、`deleteTask` **没有**发布该事件。
- `org.lhy.iotplatform.event.DeviceConfigChangedEvent`：空 `final` 标记事件类。
- `org.lhy.iotplatform.convert.DeviceDataConvert`：
  - `DEFAULT_POINT_KEY = "value"`；
  - `toEntity` 中 `pointKey == null || pointKey.isBlank() ? "value" : pointKey.trim()`。
- `org.lhy.iotplatform.config` 配置属性类：
  - `IngestProperties`（`@ConfigurationProperties(prefix = "iot.ingest")`）：`batchSize=100`、`flushIntervalMs=500`、`retryBaseBackoffMs=1000`、`retryMaxBackoffMs=30000`、`recordMaxAttempts=3`、`queueCapacity=10000`、`deadLetterDir="data/dead-letter"`。
  - `IngestQualityProperties`（`@ConfigurationProperties(prefix = "iot.ingest.quality")`）：`refreshIntervalMs=30000`、`negativeCacheTtlMs=5000`、`summaryIntervalMs=60000`。
  - `MqttProperties`（`@ConfigurationProperties(prefix = "iot.mqtt")`）：`brokerUrl="tcp://localhost:1883"`、`subscriberClientId="iot-platform-sub"`、`publisherClientIdPrefix="platform-publisher-"`、`dataTopic="device/+/data"`、`heartbeatTopic="device/+/heartbeat"`、`collectorStatusTopic="collector/+/status"`、`commandAckTopic="device/+/cmd/ack"`、`qos=1`。
- 控制校验相关：
  - `org.lhy.iotplatform.validation.PointValueValidator`：
    - 支持 `UINT16/INT16` 需 1 个寄存器，`UINT32/INT32/FLOAT32` 需 2 个寄存器；
    - 32 位类型校验字节序 `ABCD/CDAB/BADC/DCBA`；
    - `scaleFactor` 不能为 0；整型按 `(value - offset) / scale` 换算后必须为整数并校验 `UINT16/INT16/UINT32/INT32` 范围；`FLOAT32` 校验有限值范围。
  - `org.lhy.iotplatform.validation.TaskCoverageValidator`：
    - `MAX_REGISTERS_PER_READ = 125`，地址范围上限 `65536`；
    - 任务必须启用、`id > 0`、地址/数量/轮询周期合法（`pollIntervalMs >= 1`），点位起止需完整落在任一有效任务范围内。
  - `ControlController`（历史说明，最新行为见上方 `8dcee35` 小节）：`@RequestMapping("/api/devices/{deviceId}/points/{pointKey}")` + `@PostMapping("/control")`；当前返回 202、预插 `device_command` 并发布带 commandId/attempt/expiresAt 的指令，由平台追踪 ACK/重试/超时，不再是“无执行 ACK”。
- 死信与异常处理（`cd7349c`/`b5fa2b3` 重构，原 `DeadLetterWriter` 已不存在）：
  - `deadletter/DeadLetterStore` 接口：`void write(DeadLetterRecord record)`；`DeadLetterRecord` 记录模型（data/attempts/errorType/error 等）；`DeadLetterErrorType` 原因分类（含 `QUEUE_OVERFLOW`）。
  - `MysqlDeadLetterStore`（`@Primary`）：写 `device_data_dead_letter`，同键 `(device_id,point_key,event_time)` 重复失败原地 UPSERT（`attempts` 取历史最大），**不改写 status/replay_count**（RESOLVED/ABANDONED 终态不复活）；写表失败降级 `JsonlDeadLetterStore`。
  - `JsonlDeadLetterStore`（原 `DeadLetterWriter` 重构）：追加 `iot.ingest.dead-letter-dir` 下 `yyyy-MM-dd.jsonl`，作为数据库故障期间的兜底，方法 `synchronized`；降级 JSONL 暂无自动导回工具。
  - `IngestErrorClassifier`：入库与重放共用的异常分类（连接类/数据类/未知）与 `rootMessage` 提取。
  - `GlobalExceptionHandler`：`ApiException`、参数校验、约束冲突、请求体不可读（返回 `400` “请求体格式错误”）、类型不匹配、数据约束冲突（`409`）、未知异常（`500`）统一转 `ApiError`。
- 最新模块：契约冻结与 API 标准化（`5d59e68`）
  - `config/GlobalResponseAdvice`（`ResponseBodyAdvice`）：成功响应统一包裹 `ApiResponse.ok(body)` → `{code:0,message:"ok",data,timestamp}`；`null`/`ApiError`/已是 `ApiResponse`/`String` 返回值不包裹；排除路径 `/api/collector/config`、`/v3/api-docs`、`/swagger-ui`、`/webjars` 前缀。
  - `dto/security/PageRequest(page,size)`：默认 1/20，`page>=1`、`size` 夹在 `1..100`；`PageResult{records,total,page,size}`；设备/点位/任务/用户/角色/权限/审计日志全部列表接口统一分页。
  - `config/OpenApiConfig` + springdoc 2.6.0：`/v3/api-docs`、`/swagger-ui.html`，GET 白名单可达。
  - `sql/06_contract.sql`：`command:query` 权限拆分（查询与下发/取消/重试分离），operator 补授。
- 最新模块：控制面收敛（`b622f25` + `bc0093c`）
  - `DeviceStatusServiceImpl`：目标查询 `ORDER BY device_id FOR UPDATE` 行锁；离线/超时逐行条件 UPDATE，仅 `updated>0` 才写 `device_status_history`；`applyHeartbeats/markDisabled/markHeartbeatTimeouts` 事务化异常回滚；`writeHistory` 发布 `DeviceStatusChangedEvent`。
  - `DeviceController`：`GET /api/devices/{deviceId}/status/history` 分页（`device:view`）。
  - `CommandController`：`GET /api/commands` 分页列表（设备/状态过滤，`command:query`）、`POST /{commandId}/cancel`（仅 SENT）、`POST /{commandId}/retry`（新建指令、原记录保留），写操作 `control:execute` + 审计。
  - `CommandProperties.offlinePolicy`：`LENIENT`（默认，离线不 fail-fast 等 ACK 超时）/`STRICT`（设备离线快速拒绝下发）；`DeviceCommandServiceImpl` 受理/ACK/取消/超时/重试处发布 `CommandStatusChangedEvent`（重读指令复用 REST DTO）。
  - `DeviceStatusIngestor`/`CommandAckIngestor`：队列满丢弃累计计数 + WARN 节流，心跳与 ACK 队列相互独立各自单线程消费。
- 最新模块：死信治理（`b5fa2b3`）
  - `DeadLetterProperties`（`iot.dead-letter`）：`maxReplayAttempts=5`、`replayBatchLimit=50`、`maxReplayBatchLimit=200`。
  - `DeadLetterService(Impl)`：分页检索/详情；单条重放返回 202；批量重放默认 50 硬上限 200；放弃转 ABANDONED。重放走独立事务直接 `insertIgnoreOne` 幂等入库，**不进内存缓冲队列**；重放前 `WHERE status='PENDING' AND replay_count < max` 条件更新原子抢额度；成功置 RESOLVED，失败只累加当前行 `replay_count`/`last_error`（不产生新死信行），达上限转 ABANDONED 后拒绝重放（409）。
  - `DeadLetterController`（`/api/dead-letters`）：GET 列表/`{id}` 详情（`deadletter:view`）、POST `/{id}/replay`、POST `/replay`、POST `/{id}/abandon`（`deadletter:replay` + `@OperateLog(module=DEAD_LETTER)`）。
- 最新模块：实时看板 WebSocket（`c8bf315`，仅后端）
  - `config/WebSocketProperties`（`iot.websocket`）：`enabled=true`、`path=/ws/dashboard`、`allowedOrigins={}`（默认仅同源）、`authTimeoutMs=5000`、`maxSessions=200`、`sendTimeLimitMs=10000`、`sendBufferSizeBytes=524288`、`sessionCheckIntervalMs=60000`、`sessionIdleTimeoutMs=120000`、`pushCoreSize=2/pushMaxSize=4/pushQueueCapacity=2000`、`maxTextMessageBytes=8192`。
  - `config/WebSocketConfig`：`@EnableWebSocket`；**开关只控制端点注册，推送线程池 Bean 始终注册**（否则 enabled=false 时 `DashboardPushService` 缺 Bean 启动失败）；`LenientServerContainerFactoryBean` 守卫子类应用容器空闲超时/文本缓冲（MockMvc 模拟容器无 `ServerContainer` 属性时跳过，真实 Tomcat 生效）；线程池有界 + 命名 + AbortPolicy。
  - `ws/DashboardTopic`：`DATA→data:view`、`DEVICE_STATUS→device:view`、`COMMAND_STATUS→command:query`，不新增权限种子。
  - `ws/DashboardMessage` 下行信封 `{type,timestamp,payload}`；`DashboardClientFrame` 上行 `auth/subscribe/unsubscribe/ping`。
  - `ws/DashboardSession`：authenticate + 订阅过滤（缺省不变/空数组重置/subscribe 并集/unsubscribe 差集）+ `ConcurrentWebSocketSessionDecorator`（TERMINATE）背压；`send` 显式捕获 `IOException | IllegalStateException | SessionLimitExceededException`（后者继承 RuntimeException），超限 `close(SESSION_NOT_RELIABLE)`。
  - `ws/DashboardSessionRegistry`：会话注册/上限/移除；`@PreDestroy closeAllSessions()` 以 1001 GOING_AWAY 关闭全部会话并清空。
  - `ws/DashboardHandshakeInterceptor`：query token 校验（401/403/503），无 token 放行标记 pendingAuth。
  - `ws/DashboardWebSocketHandler`：首帧 auth（失败 4001/超时 4002/失效 4003）、subscribe/unsubscribe/ping、会话周期复核（60s）、closed/transportError 清理。
  - `ws/DashboardPushService`：序列化一次、按 deviceId 分组、按会话权限/订阅裁剪、投递独立线程池，队列满丢弃计数；无会话跳过序列化。
  - `ws/DashboardEventListener`：三个 `@TransactionalEventListener(AFTER_COMMIT, fallbackExecution=true)` 只做映射入队，不做网络 IO。
  - `dto/dashboard/RealtimeDataItem`、`DeviceStatusPayload`；`event/RealtimeDataEvent(rows)`、`DeviceStatusChangedEvent`、`CommandStatusChangedEvent`。

### 5.3 平台 REST API 清单（代码中存在，最新 `c8bf315`）
- **统一契约（`5d59e68` 冻结）**：成功响应统一 `ApiResponse{code:0,message:"ok",data,timestamp}`（`GlobalResponseAdvice` 包裹）；错误统一 `ApiError`；全部列表接口 `PageRequest(page,size)`（默认 1/20，size≤100）→ `PageResult{records,total,page,size}`。例外不包裹：驱动配置快照 `/api/collector/config`、OpenAPI/Swagger 文档端点、String 返回值。
- **文档端点**：`GET /v3/api-docs`、`GET /swagger-ui.html`（springdoc，GET 白名单）。
- 认证：`POST /api/auth/login`（白名单）、`POST /api/auth/logout`（204）、`GET /api/auth/me`、`POST /api/auth/changePassword`（204）。除白名单（login、collector config、WS 握手 GET、文档 GET）外均需 `Authorization: Bearer <token>`（或裸 token），缺失/无效 401、Redis 不可用 503、权限不足 403。
- 用户：`GET/POST /api/users`、`PUT/DELETE /api/users/{userId}`、`PUT /api/users/{userId}/roles`（204）；权限 `user:view/add/update/delete/assignRole`。
- 角色：`GET/POST /api/roles`、`PUT/DELETE /api/roles/{roleId}`、`PUT /api/roles/{roleId}/permissions`（204）；权限 `role:view/add/update/delete/assignPerm`。
- 权限：`GET/POST /api/permissions`、`PUT/DELETE /api/permissions/{permId}`；权限 `perm:view/add/update/delete`。
- 审计日志：`GET /api/audit/logs`（分页查询，`log:view`）。
- 设备：`GET/POST /api/devices`、`GET/PUT/DELETE /api/devices/{deviceId}`（DELETE 支持 `cascade`，默认 `false`）；权限 `device:view/add/update/delete`。设备响应含在线/可达/离线原因/采集器 ID 等状态字段；更新接口不覆盖这些状态字段；禁用设备立即标记离线。**`GET /api/devices/{deviceId}/status/history`**（`b622f25`，分页查询 online 翻转历史，`device:view`）。
- 点位：`GET/POST /api/devices/{deviceId}/points`、`PUT/DELETE /api/devices/{deviceId}/points/{pointKey}`；权限 `point:view/add/update/delete`。
- 采集任务：`GET/POST /api/devices/{deviceId}/tasks`、`PUT/DELETE /api/devices/{deviceId}/tasks/{taskId}`；权限 `task:view/add/update/delete`。
- 配置快照：`GET /api/collector/config`（白名单，供驱动拉取，**不包裹统一响应**）。
- 历史数据：`GET /api/devices/{deviceId}/data`，可选 `pointKey`、`from`、`to`、`limit`（默认 100，上限 500）；权限 `data:view`。
- 控制指令：`POST /api/devices/{deviceId}/points/{pointKey}/control`（202，权限 `control:execute`，请求体 `{"value": ...}`，返回 `PointControlResponse`）；`GET /api/commands/{commandId}`（权限 **`command:query`**，`5d59e68` 拆分，返回 `CommandStatusResponse`，不存在 404）；**`GET /api/commands`**（分页列表，设备/状态过滤，`command:query`）、**`POST /api/commands/{commandId}/cancel`**（仅 SENT，`control:execute`）、**`POST /api/commands/{commandId}/retry`**（新建指令、原记录保留，`control:execute`）（`b622f25`）。
- 死信（`b5fa2b3`）：`GET /api/dead-letters`（分页，可按状态/设备过滤）、`GET /api/dead-letters/{id}`（详情）——`deadletter:view`；`POST /api/dead-letters/{id}/replay`（单条重放，202）、`POST /api/dead-letters/replay`（批量，默认 50 上限 200）、`POST /api/dead-letters/{id}/abandon`（放弃）——`deadletter:replay`，写操作记审计（`AuditModule.DEAD_LETTER`）。
- 实时看板（`c8bf315`，非 REST）：`GET /ws/dashboard` WebSocket 升级端点，详见 5.2 最新模块与 README「实时看板 WebSocket」章节。
- 内置 RBAC 种子：`admin` 拥有全部 **32** 项权限（`admin/admin123`）；`operator` 拥有 `device:view, point:view, task:view, data:view, control:execute, command:query`（`5d59e68` 补授）。完整权限清单见 `sql/03_security.sql` + `06_contract.sql` + `09_dead_letter.sql` 与 README。
- 审计说明：写操作（用户/角色/权限/设备/点位/任务增删改、分配角色/权限、控制指令下发/取消/重试、死信重放/放弃等标注 `@OperateLog` 的方法）异步记录 `sys_operate_log`；403 权限拒绝与登录失败不记录。

### 5.4 驱动侧关键文件（最新，含 `2c3c04b`/`8dcee35`/`3812d4c`/`9500902` 增强）
- 入口：`modbus-driver/src/main/java/org/lhy/modbusdriver/ModbusDriverApplication.java`（`@SpringBootApplication`、`@ConfigurationPropertiesScan`、`@EnableScheduling`）。
- `CollectorRuntime`：启动时加载配置并连接 MQTT；`@PreDestroy shutdown()` 顺序（幂等，`shuttingDown` 标记）：`configLoader.stop()` → `taskScheduler.shutdown()` → `heartbeatPublisher.stop()` → `mqttGateway.close()`（先排空命令线程池，再发布 `OFFLINE/SHUTDOWN` 并断开）→ `connectionManager.closeAll()`。
- `CollectorTaskScheduler`：`ScheduledThreadPoolExecutor`（默认 4 线程）；`schedule(runtime, task)` 按 `pollIntervalMs` 固定延迟，按 `taskId` 保存 `ScheduledFuture`；`shutdown()` 调用 `executor.shutdown()` 并 `awaitTermination(shutdownJoinTimeoutMs=6000ms)`，超时 `shutdownNow()` 并 WARN。
- `DeviceConnectionManager`：每设备 `DeviceSession` 带 `ReentrantLock`；正常采集/控制 `tryLock(deviceLockWaitMs=1000ms)`，拿不到锁跳过/返回 `AccessResult.skipped()`；`closeAndRemove` 用 3s 锁超时；Modbus 断线重连指数退避 1s→30s（±20% 抖动）；`AccessResult` 表示 `ok/unreachable/skipped`；`execute(device, action)` 在执行失败（`ModbusIOException`）时清理缓存连接并重试一次，仍失败抛出。
- `DeviceHealthTracker`：内存记录每设备 `modbusReachable` 与 `lastCollectSuccessAt`；采集成功记录 `true` + 当前 epoch 毫秒，失败记录 `false` 并保留上次成功时间；`snapshot` 对未采集设备返回 `false/null`；`retainDevices` 移除已不在配置中的设备。
- `HeartbeatPublisher`：`@Scheduled(fixedDelayString="${iot.collector.heartbeat-interval-ms:10000}", initialDelay 同值)`；`updateDevices` 接收当前设备快照并 `retainDevices`；`publishOnce` 用 `publishLock` 串行遍历设备调用 `mqttGateway.publishHeartbeat(deviceId, reachable, lastCollectSuccessAt)`；`stop()` 等待在途发布并停止调度；`@PreDestroy` 销毁。
- `CommandHandler`：
  - `MAX_ERROR_MESSAGE_LENGTH=255`、`MAX_CACHED_ACKS=4096`、`ConcurrentHashMap<String, CachedAck>`；
  - 解析要求 `commandId` 非空、`pointKey` 非空、`value` 非空、`attempt>=1`、`expiresAt>0`，否则 WARN 丢弃不 ACK；
  - 去重缓存命中且未过期直接按缓存结果 ACK（携带当前请求 `attempt`，不再写 Modbus）；过期缓存移除；
  - 校验顺序：`expiresAt < now` → `COMMAND_EXPIRED`（永久失败，缓存）；`findPoint` 不存在 → `POINT_NOT_FOUND`（永久，缓存）；`!writable` → `POINT_READONLY`（永久，缓存）；`PointEncoder.encode` 异常 → `INVALID_VALUE`（永久，缓存）；`DeviceConnectionManager.execute` 写入：单寄存器 `writeSingleRegister(slaveId, registerAddress, value)`、多寄存器 `writeMultipleRegisters(slaveId, registerAddress, int[])`（以点位 `registerAddress` 为准，不写任务起始地址）；返回 `AccessResult` 非执行时 `deviceUnreachable` → `DEVICE_UNREACHABLE`（可重试，不缓存），否则 `CHANNEL_BUSY`（可重试，不缓存）；`ModbusIOException` → `MODBUS_IO_ERROR`（可重试，不缓存）；`ModbusProtocolException` → `MODBUS_PROTOCOL_ERROR`（永久，不缓存）；其他异常 → `INTERNAL_ERROR`（永久，不缓存）；
  - 成功 ACK 后缓存；缓存按 `commandDedupTtlMs`（默认 120000ms，最小 1ms）过期清理，超过 4096 时淘汰最旧条目；
  - ACK 字段：`commandId, deviceId, status, errorCode, errorMessage, retryable, attempt, collectorId, timestamp`；`errorMessage` 最长 255。
- `MqttGateway`：
  - 常量 `COMMAND_TOPIC="device/+/cmd"`；队列容量 100、发布队列满 WARN 10s 节流；`collectorId` 允许 `^[A-Za-z0-9_-]+$`；
  - `@PostConstruct init()` 校验 collectorId 并固定 `statusEpochMs = System.currentTimeMillis()`；连接/重连时订阅 `device/+/cmd` 并发布 retained `collector/{collectorId}/status`（`ONLINE/CONNECTED`，timestamp 使用进程固定 `statusEpochMs`）；
  - **首次连接重试（`3812d4c`）**：Broker 端口已监听但 MQTT 协议栈未就绪（EMQX 容器启动竞态，`Connection lost/EOFException`）时按指数退避重试（默认 5 次、`connectRetryBaseDelayMs=500`→`connectRetryMaxDelayMs=5000` 封顶），每次重试重建客户端与线程池隔离半连接状态；重试耗尽抛最后一次异常交由 Spring 启动失败处理；只作用于首次连接，建连后断线由 Paho `automaticReconnect` 处理；
  - MQTT options：automaticReconnect、连接超时 5s、keepAlive 30s、遗嘱 retained QoS 1：`OFFLINE/LWT/statusEpochMs`；
  - 单线程命令执行器 `ThreadPoolExecutor(1,1,0, ArrayBlockingQueue(100), thread "command-handler", AbortPolicy)`；`onCommand` 解析 `device/{id}/cmd` 设备号后提交命令处理，队列满/已关闭丢弃并 WARN；
  - 状态发布使用独立单线程 `collector-status-publisher`，`publish` + `waitForCompletion(3000ms)`；
  - `close()`：先关闭命令执行器（`awaitTermination(shutdownJoinTimeoutMs)`，超时 `shutdownNow()`），标记 closed，关闭状态执行器（2s），再发布 retained `OFFLINE/SHUTDOWN`（timestamp 当前时间），最后 `disconnect/close`；
  - 心跳 payload：`deviceId, collectorId, timestamp, modbusReachable, lastCollectSuccessAt`（不可达时显式 null）。
- 其他关键类：`CollectorConfigLoader`、`CollectorTaskExecutor`（`9500902` 起采集成功时记录采集时刻并在数据报文携带 `eventTime`，ISO-8601 UTC Instant，重投不变）、`TaskRegistry`、`TaskRuntime`、`PointDecoder`、`PointEncoder`、`DeviceConnectionManager`；配置类 `CollectorProperties`、`MqttProperties`（`3812d4c` 增 `connectRetryBaseDelayMs=500`/`connectRetryMaxDelayMs=5000`）。
- 驱动默认配置（`CollectorProperties` / `application.example.yaml`）：
  - `iot.collector.id=collector-01`、`config-url=http://localhost:8080/api/collector/config`、`refresh-interval-ms=30000`、`heartbeat-interval-ms=10000`、`request-timeout-ms=3000`、`device-lock-wait-ms=1000`、`scheduler-pool-size=4`、`shutdown-join-timeout-ms=6000`、`reconnect-base-backoff-ms=1000`、`reconnect-max-backoff-ms=30000`、`command-dedup-ttl-ms=120000`；
  - MQTT：`broker-url=tcp://localhost:1883`、`client-id=modbus-driver-01`、`qos=1`、`connect-retry-base-delay-ms=500`、`connect-retry-max-delay-ms=5000`。

### 5.5 配置示例文件（最新 `c8bf315`）
- `iot-platform/src/main/resources/application.example.yaml`:
  - `spring.datasource.url=jdbc:mysql://127.0.0.1:3307/iot_platform?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true`，`username: root`，`password: ${MYSQL_ROOT_PASSWORD:123456}`，`driver-class-name: com.mysql.cj.jdbc.Driver`
  - `spring.data.redis`：`host: ${REDIS_HOST:localhost}`、`port: ${REDIS_PORT:6380}`
  - `springdoc`（`5d59e68`）：`api-docs.path: /v3/api-docs`、`swagger-ui.path: /swagger-ui.html`
  - `mybatis-plus.configuration.map-underscore-to-camel-case: true`
  - `iot.mqtt`：`broker-url: tcp://localhost:1883`、`subscriber-client-id: iot-platform-sub`、`publisher-client-id-prefix: platform-publisher-`、`data-topic: device/+/data`、`heartbeat-topic: device/+/heartbeat`、`collector-status-topic: collector/+/status`、`command-ack-topic: device/+/cmd/ack`、`qos: 1`
  - `iot.device-status`：`heartbeat-timeout-ms: 30000`、`check-interval-ms: 5000`、`queue-capacity: 10000`、`batch-size: 200`
  - `iot.command`：`ack-timeout-ms: 5000`、`max-attempts: 3`、`scan-interval-ms: 1000`、`ack-queue-capacity: 1000`、`offline-policy: lenient`（`b622f25`，lenient=等 ACK 超时/strict=离线快速拒绝）
  - `iot.ingest`：`batch-size: 100`、`flush-interval-ms: 500`、`retry-base-backoff-ms: 1000`、`retry-max-backoff-ms: 30000`、`record-max-attempts: 3`、`queue-capacity: 10000`、`dead-letter-dir: data/dead-letter`（`b5fa2b3` 起语义为**死信写表失败时的 JSONL 降级目录**）
  - `iot.ingest.quality`：`refresh-interval-ms: 30000`、`negative-cache-ttl-ms: 5000`、`summary-interval-ms: 60000`
  - `iot.dead-letter`（`b5fa2b3`）：`max-replay-attempts: 5`、`replay-batch-limit: 50`、`max-replay-batch-limit: 200`
  - `iot.websocket`（`c8bf315`）：`enabled: true`、`path: /ws/dashboard`、`allowed-origins: []`（默认仅同源）、`auth-timeout-ms: 5000`、`max-sessions: 200`、`send-time-limit-ms: 10000`、`send-buffer-size-bytes: 524288`、`session-check-interval-ms: 60000`、`session-idle-timeout-ms: 120000`、`push-core-size: 2`、`push-max-size: 4`、`push-queue-capacity: 2000`、`max-text-message-bytes: 8192`
  - `iot.security`：`token-ttl-seconds: 7200`、`perm-cache-ttl-seconds: 1800`
  - `iot.audit`：`core-size: 2`、`max-size: 8`、`queue-capacity: 200`
- `modbus-driver/src/main/resources/application.example.yaml`：
  - `iot.collector`：`id: collector-01`、`config-url: http://localhost:8080/api/collector/config`、`refresh-interval-ms: 30000`、`heartbeat-interval-ms: 10000`、`request-timeout-ms: 3000`、`device-lock-wait-ms: 1000`、`scheduler-pool-size: 4`、`shutdown-join-timeout-ms: 6000`、`reconnect-base-backoff-ms: 1000`、`reconnect-max-backoff-ms: 30000`、`command-dedup-ttl-ms: 120000`
  - `iot.mqtt`：`broker-url: tcp://localhost:1883`、`client-id: modbus-driver-01`、`qos: 1`、`connect-retry-base-delay-ms: 500`、`connect-retry-max-delay-ms: 5000`（`3812d4c`）
- 两个项目的 `application.example.yaml` 都不会被 Spring Boot 自动加载；只有复制/重命名为本地 `application.yaml` 才生效。本地 `application.yaml` 已存在，禁止覆盖，禁止提交。已有本地配置如缺少新模块配置项（`iot.dead-letter`、`iot.websocket`、`offline-policy`、驱动 connect-retry 等），需自行补充（本会话未读取/修改本地 `application.yaml`）；缺省时使用代码默认值。

### 5.6 测试基础设施（Testcontainers，最新）
- `iot-platform/src/test/java/org/lhy/iotplatform/support/AbstractIntegrationTest.java`
  - `@SpringBootTest` + `@ActiveProfiles("test")`；静态单例容器（`MYSQL`、`EMQX`、`REDIS` 一起启动）：
    - `MYSQL`：`MySQLContainer`，`mysql:8.0`，库 `iot_platform`，用户名/密码 `test`/`test`，`TZ=Asia/Shanghai`；用 `MountableFile.forClasspathResource` 把 **9 个脚本**挂载到容器初始化目录：`db/schema.sql`→`01_schema.sql`、`db/02_device_task.sql`→`02_device_task.sql`、`db/03_security.sql`→`03_security.sql`、`db/04_device_status.sql`→`04_device_status.sql`、`db/05_command.sql`→`05_command.sql`、`db/06_contract.sql`→`06_contract.sql`、`db/07_dedup_event_time.sql`→`07_dedup_event_time.sql`、`db/08_device_status_history.sql`→`08_device_status_history.sql`、`db/09_dead_letter.sql`→`09_dead_letter.sql`（不用 `withInitScript`，原因见 9.1）。
    - `EMQX`：`GenericContainer`，`emqx/emqx:6.3.3`，暴露 1883，`Wait.forListeningPorts(1883)`，启动超时 90 秒。
    - `REDIS`：`GenericContainer`，`redis:7`，暴露 6379，启动超时 60 秒。
  - `@DynamicPropertySource` 注入：`spring.datasource.url` = `jdbc:mysql://<host>:<随机映射端口>/iot_platform?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true`、容器用户名/密码、`iot.mqtt.broker-url=tcp://<host>:<随机端口>`、`spring.data.redis.host/port` 指向 Redis 容器随机端口。
  - `iot-platform/src/test/resources/application-test.yaml`（测试占位配置，运行时容器地址覆盖）：
    - `spring.application.name: iot-platform`、datasource `127.0.0.1:3306` test/test、redis `127.0.0.1:6379`、`mybatis-plus` 驼峰映射 + `NoLoggingImpl`；
    - `iot.mqtt`：`broker-url: tcp://127.0.0.1:1883`、`subscriber-client-id: iot-platform-test-sub`、`publisher-client-id-prefix: iot-platform-test-pub-`、`data-topic/heartbeat-topic/collector-status-topic/command-ack-topic`、`qos: 1`；
    - `iot.device-status`：`heartbeat-timeout-ms: 1500`、`check-interval-ms: 200`、`queue-capacity: 1000`、`batch-size: 50`；
    - `iot.command`：`ack-timeout-ms: 1000`、`max-attempts: 2`、`scan-interval-ms: 100`、`ack-queue-capacity: 1000`；
    - `iot.ingest`：`batch-size: 100`、`flush-interval-ms: 500`、`retry-base-backoff-ms: 1000`、`retry-max-backoff-ms: 30000`、`record-max-attempts: 3`、`queue-capacity: 10000`、`dead-letter-dir: target/test-dead-letter`；`quality` 30000/5000/60000；
    - `iot.security`：`token-ttl-seconds: 7200`、`perm-cache-ttl-seconds: 1800`；`iot.audit`：`core-size: 2`、`max-size: 8`、`queue-capacity: 200`。
  - 平台测试类（28 类 168 用例，`c8bf315` 时点）：`IotPlatformApplicationTests`（2）、`DataSubscriberTest`（4）、`ApiContractTest`（3）、`OpenApiContractTest`（1）、`SecurityIntegrationTest`（6）、`DeviceStatusIntegrationTest`（3）、`DeviceStatusHistoryIntegrationTest`（2）、`DeviceCommandIntegrationTest`（6）、`CommandManagementIntegrationTest`（5）、`DeviceDataDedupIntegrationTest`（3）、`DeadLetterReplayIntegrationTest`（10）、`DashboardWebSocketIntegrationTest`（11，RANDOM_PORT 真实 Tomcat + `StandardWebSocketClient`，`@MockBean DataSubscriber` 避免共享上下文 MQTT clientId 争用）、`DeviceStatusIngestorTest`（4）、`CommandAckIngestorTest`（3）、`WebSocketConfigTest`（7）、`JsonlDeadLetterStoreTest`（3）、`MysqlDeadLetterStoreTest`（6）、`IngestDeviceRegistryTest`（7）、`IngestMessageValidatorTest`（12）、`IngestQualityMonitorTest`（4）、`PointValueValidatorTest`（7）、`TaskCoverageValidatorTest`（8）、ws 包 `DashboardSessionTest`（9）、`DashboardHandshakeInterceptorTest`（8）、`DashboardPushServiceTest`（8）、`DashboardWebSocketHandlerTest`（19）、`DashboardSessionRegistryTest`（4）、`DashboardEventListenerTest`（3）。
- `modbus-driver/src/test/java/org/lhy/modbusdriver/support/AbstractIntegrationTest.java`
  - `@SpringBootTest` + `@ActiveProfiles("test")`；
  - 静态 `EMQX`（`emqx/emqx:6.3.3`，同平台侧）；静态 JDK `HttpServer` 配置桩绑定 `127.0.0.1:0`，`/api/collector/config` 返回 `{"version":"test-empty","generatedAt":"2026-12-16T00:00:00Z","devices":[]}`，`synchronized` 统计 `CONFIG_REQUEST_COUNT`；
  - `@DynamicPropertySource` 注入 `iot.mqtt.broker-url` 与 `iot.collector.config-url=http://127.0.0.1:<随机端口>/api/collector/config`。
  - `modbus-driver/src/test/resources/application-test.yaml`：`spring.application.name: modbus-driver`；`iot.collector.id: test-collector-01`、`config-url: http://127.0.0.1:18080/api/collector/config`（占位被覆盖）、`refresh-interval-ms: 300000`、`heartbeat-interval-ms: 60000`、`request-timeout-ms: 3000`、`device-lock-wait-ms: 1000`、`scheduler-pool-size: 4`、`shutdown-join-timeout-ms: 6000`、`reconnect-base-backoff-ms: 1000`、`reconnect-max-backoff-ms: 30000`、`command-dedup-ttl-ms: 60000`；`iot.mqtt.broker-url: tcp://127.0.0.1:1883`（占位）、`client-id: modbus-driver-test`、`qos: 1`。
  - 驱动测试类（9 类 40 用例）：`ModbusDriverApplicationTests`（3：`contextLoads`、`testcontainersProvideBrokerAndConfigStub`、`runtimePublishesRetainedCollectorOnlineStatus`）、`MqttGatewayIntegrationTest`（3，`9500902` 增 eventTime 断言）、`CommandHandlerTest`（10）、`CollectorTaskExecutorTest`（3）、`DeviceHealthTrackerTest`（2）、`HeartbeatPublisherTest`（1）、`MqttGatewayTest`（7，`3812d4c` 增首次连接重试 5 项）、`PointDecoderTest`（6）、`PointEncoderTest`（5）。
- 构建与清理：
  - `iot-platform/pom.xml` 的 `<testResources>` 把 `${project.basedir}/../sql` 复制到 `target/test-classes/db/`（含全部 9 个脚本）；
  - 测试不改动本地库、`iot-platform/data`、死信目录；容器使用随机映射端口，与 Compose 端口/命名卷互不影响；
  - 容器由 Testcontainers Ryuk 自动清理，Maven 退出后数秒内可能仍可见，约 10 秒内自动消失，不要手工删除。

### 5.7 GitHub Actions CI（当前版本，`fe3f0f3` 起经 `f6baf1d`/`bc95e51`/`b622f25` 更新）
- 文件：`.github/workflows/ci.yml`。
- 触发：`push` 到 `main`、`pull_request` 到 `main`（两者均 `paths-ignore: ['**.md']`，纯 Markdown 变更不触发），以及 `workflow_dispatch`。
- 权限与并发：`permissions: contents: read`；`concurrency: group: ci-${{ github.workflow }}-${{ github.ref }}, cancel-in-progress: true`。
- Job：`test`，显示名 `test (${{ matrix.module }})`，`runs-on: ubuntu-latest`，`timeout-minutes: 20`，`strategy.fail-fast: false`，矩阵 `module: [iot-platform, modbus-driver]`；`defaults.run.working-directory: ${{ matrix.module }}`。
- Steps：
  1. `actions/checkout@v5`（`b622f25` 由 v4 升级）；
  2. `actions/setup-java@v5`（`b622f25` 由 v4 升级）：`distribution: temurin`、`java-version: '21'`、`cache: maven`、`cache-dependency-path: '**/pom.xml'`；
  3. `Run tests`：`mvn -B -ntp test`；
  4. `Upload surefire reports`：仅 `if: failure()`，`actions/upload-artifact@v4`，`name: surefire-${{ matrix.module }}`，`path: ${{ matrix.module }}/target/surefire-reports/`，`if-no-files-found: ignore`。
- 设计理由：`ubuntu-latest` 预装 Docker，Testcontainers 可直接启动 MySQL / EMQX / Redis，无需 service 容器或本地 Compose；JDK 21 与两个 `pom.xml` 的 `java.version=21` 一致；矩阵并行且互不掩盖失败；失败时保留 Surefire 报告便于排查；未引入 Maven Wrapper（沿用 runner 预装 Maven，版本未固定）。
- README 变更：标题下有 CI 徽章；“已知限制”和路线图持续同步（README 现为权威行为/接口/配置/限制/路线图文档）。
- 最近 GitHub Actions 运行记录（`gh run list`，2026-12-23 核对；时间均为 UTC 约数）：
  - `51257098561` head `c8bf315` `success`，`2026-12-23T05:32:13Z` 起（约 1m50s），实时看板 WebSocket；job `test (iot-platform)` 1m38s **168/168**、job `test (modbus-driver)` 51s **40/40**。
  - `51054363616` head `b5fa2b3` `success`，`2026-12-22T12:12:35Z` 起（约 1m46s），死信重放与 MySQL 化。
  - `51019717256` head `bc0093c` `success`，`2026-12-22T09:14:59Z` 起（约 1m43s），状态翻转原子化修复验证。
  - `50994532424` head `b622f25` `failure`，`2026-12-22T06:52:53Z` 起，`DeviceStatusHistoryIntegrationTest` 历史重复（Expected size 1 but was 3）与分页计数（expected 3 but was 2）：UTC 时区错位 + 先查后改并发窗口，由 `bc0093c` 修复。
  - `50985641700` head `cd7349c` `success`，`2026-12-22T05:57:27Z` 起，DeadLetterStore 抽象。
  - `50975859650` head `9500902` `success`，`2026-12-22T04:52:39Z` 起，eventTime 幂等。
  - `50830060947` head `3812d4c` `success`，`2026-12-21T15:07:47Z` 起，value 校验与 MQTT 首次连接重试。
  - `50731418062` head `5d59e68` `failure`，`2026-12-21T04:55:17Z` 起，驱动 `MqttGatewayIntegrationTest`/`ModbusDriverApplicationTests` 上下文启动 `MqttException: Connection lost`（`EOFException`）：EMQX 容器端口已监听但协议栈未就绪的启动竞态，由 `3812d4c` 首次连接重试修复。
  - `50611480374` head `8dcee35` `success`，`2026-12-20T10:08:23Z`–`10:09:52Z`（约 1m29s），控制指令生命周期（当时 94 测试）。
  - `50259574756` head `54cf1af` `success`，`2026-12-18T08:44:51Z`–`08:46:10Z`（约 1m19s），时区修复验证。
  - `50245671157` head `2c3c04b` `failure`，`2026-12-18T07:08:45Z`–`07:10:13Z`（约 1m28s），JVM UTC 时区导致设备状态时间参数不一致，由 `54cf1af` 修复。
  - `50224231357` head `27dafad` `success`，`2026-12-18T04:22:57Z`–`04:24:22Z`（约 1m25s）。
  - `50045420440` head `bc95e51` `success`，`2026-12-17T11:46:27Z`–`11:47:24Z`（约 57s）。
  - `50036470523` head `f6baf1d` `success`，`2026-12-17T10:55:37Z`–`10:56:42Z`（约 1m05s）。
  - 历史首跑（已过时）：`50011812148` head `f54bacd` `success`，2026-12-17T08:36:45Z 约 1m11s（当时仅 48 个测试；`modbus-driver` 13 个、`iot-platform` 35 个）。
- 说明：纯文档提交（含本次交接文档更新）因 `paths-ignore: '**.md'` 不会触发新 CI 运行；不要声称文档提交有新的 Actions run。

## 6. 构建/运行/测试命令及当前结果

### 6.1 常规启动命令（README）
```bash
# 基础设施（注意：本机 6379 被本地 Redis 占用，Compose Redis 映射 6380）
docker compose up -d

# 初始化数据库（按顺序执行全部 9 个脚本；已有旧库也需补执行缺失脚本）
for f in sql/schema.sql sql/02_device_task.sql sql/03_security.sql sql/04_device_status.sql sql/05_command.sql sql/06_contract.sql sql/07_dedup_event_time.sql sql/08_device_status_history.sql sql/09_dead_letter.sql; do
  docker exec -i my-mysql mysql -uroot -p123456 < "$f"
done

# 本地配置（已有时不要覆盖；示例文件不会自动加载）
cp iot-platform/src/main/resources/application.example.yaml iot-platform/src/main/resources/application.yaml
cp modbus-driver/src/main/resources/application.example.yaml modbus-driver/src/main/resources/application.yaml

# 平台
cd iot-platform && mvn spring-boot:run

# 驱动
cd modbus-driver && mvn spring-boot:run
```
说明：`sql/04_device_status.sql`、`05_command.sql`、`06_contract.sql`、`07_dedup_event_time.sql`、`08_device_status_history.sql`、`09_dead_letter.sql` 均为幂等脚本，可重复执行；`sql/03_security.sql` 若安全表已存在需确认幂等/跳过。本地 `.env` 的密码可能与示例 `123456` 不同，实际以本地环境为准。

### 6.2 单元测试与全量测试结果

#### 6.2.1 全量测试（2026-12-23 最新结果，实时看板阶段，Testcontainers 自包含）
执行命令（2026-12-23 提交 `c8bf315` 前，与 CI 同命令）：
```bash
cd "/c/Users/29307/Desktop/iot-project" && mvn -B -ntp -f iot-platform/pom.xml test
cd "/c/Users/29307/Desktop/iot-project" && mvn -B -ntp -f modbus-driver/pom.xml test
# 时间相关改动建议追加 UTC 专项（bc0093c 修复后曾复跑 DeviceStatusHistoryIntegrationTest 2/2）
cd "/c/Users/29307/Desktop/iot-project/iot-platform" && mvn -B -ntp -Dtest=DeviceStatusHistoryIntegrationTest -DargLine="-Duser.timezone=UTC" test
```
前提：Docker Desktop 正在运行；不需要手动启动/初始化本地 MySQL/EMQX/Redis，不读取本地 `application.yaml`。
结果：两个模块均 `BUILD SUCCESS`（EXIT=0），合计 **208 个测试，0 失败、0 错误、0 跳过**（iot-platform 168、modbus-driver 40）。日志为临时文件，不在仓库；结果与 CI run `51257098561` 一致（platform 168/168 用时 1m38s、driver 40/40 用时 51s）。

| 模块 | 测试类 | Tests run | Failures | Errors | Skipped |
|---|---|---:|---:|---:|---:|
| iot-platform | `ApiContractTest` | 3 | 0 | 0 | 0 |
| iot-platform | `OpenApiContractTest` | 1 | 0 | 0 | 0 |
| iot-platform | `CommandManagementIntegrationTest` | 5 | 0 | 0 | 0 |
| iot-platform | `DashboardWebSocketIntegrationTest` | 11 | 0 | 0 | 0 |
| iot-platform | `DataSubscriberTest` | 4 | 0 | 0 | 0 |
| iot-platform | `DeadLetterReplayIntegrationTest` | 10 | 0 | 0 | 0 |
| iot-platform | `DeviceCommandIntegrationTest` | 6 | 0 | 0 | 0 |
| iot-platform | `DeviceDataDedupIntegrationTest` | 3 | 0 | 0 | 0 |
| iot-platform | `DeviceStatusHistoryIntegrationTest` | 2 | 0 | 0 | 0 |
| iot-platform | `DeviceStatusIntegrationTest` | 3 | 0 | 0 | 0 |
| iot-platform | `IotPlatformApplicationTests` | 2 | 0 | 0 | 0 |
| iot-platform | `command.CommandAckIngestorTest` | 3 | 0 | 0 | 0 |
| iot-platform | `config.WebSocketConfigTest` | 7 | 0 | 0 | 0 |
| iot-platform | `deadletter.JsonlDeadLetterStoreTest` | 3 | 0 | 0 | 0 |
| iot-platform | `deadletter.MysqlDeadLetterStoreTest` | 6 | 0 | 0 | 0 |
| iot-platform | `ingest.IngestDeviceRegistryTest` | 7 | 0 | 0 | 0 |
| iot-platform | `ingest.IngestMessageValidatorTest` | 12 | 0 | 0 | 0 |
| iot-platform | `ingest.IngestQualityMonitorTest` | 4 | 0 | 0 | 0 |
| iot-platform | `security.SecurityIntegrationTest` | 6 | 0 | 0 | 0 |
| iot-platform | `status.DeviceStatusIngestorTest` | 4 | 0 | 0 | 0 |
| iot-platform | `validation.PointValueValidatorTest` | 7 | 0 | 0 | 0 |
| iot-platform | `validation.TaskCoverageValidatorTest` | 8 | 0 | 0 | 0 |
| iot-platform | `ws.DashboardEventListenerTest` | 3 | 0 | 0 | 0 |
| iot-platform | `ws.DashboardHandshakeInterceptorTest` | 8 | 0 | 0 | 0 |
| iot-platform | `ws.DashboardPushServiceTest` | 8 | 0 | 0 | 0 |
| iot-platform | `ws.DashboardSessionRegistryTest` | 4 | 0 | 0 | 0 |
| iot-platform | `ws.DashboardSessionTest` | 9 | 0 | 0 | 0 |
| iot-platform | `ws.DashboardWebSocketHandlerTest` | 19 | 0 | 0 | 0 |
| **iot-platform 小计** | | **168** | **0** | **0** | **0** |
| modbus-driver | `ModbusDriverApplicationTests` | 3 | 0 | 0 | 0 |
| modbus-driver | `MqttGatewayIntegrationTest` | 3 | 0 | 0 | 0 |
| modbus-driver | `collector.CollectorTaskExecutorTest` | 3 | 0 | 0 | 0 |
| modbus-driver | `collector.CommandHandlerTest` | 10 | 0 | 0 | 0 |
| modbus-driver | `collector.DeviceHealthTrackerTest` | 2 | 0 | 0 | 0 |
| modbus-driver | `collector.HeartbeatPublisherTest` | 1 | 0 | 0 | 0 |
| modbus-driver | `collector.MqttGatewayTest` | 7 | 0 | 0 | 0 |
| modbus-driver | `collector.PointDecoderTest` | 6 | 0 | 0 | 0 |
| modbus-driver | `collector.PointEncoderTest` | 5 | 0 | 0 | 0 |
| **modbus-driver 小计** | | **40** | **0** | **0** | **0** |
| **合计** | | **208** | **0** | **0** | **0** |

最新阶段新增集成测试覆盖：
- `ApiContractTest`（3）/`OpenApiContractTest`（1）：统一响应包裹与排除路径、分页契约、OpenAPI 文档可达。
- `DeviceDataDedupIntegrationTest`（3）：同 `(deviceId,pointKey,eventTime)` 重投不重复落库、不同 eventTime 正常入库、缺失 eventTime 回退接收时间。
- `CommandManagementIntegrationTest`（5）：指令分页列表/过滤、取消仅 SENT、人工重试新建指令、权限边界。
- `DeviceStatusHistoryIntegrationTest`（2）：仅 online 真正翻转写历史（行锁原子化后无重复）、分页按设备过滤；时间统一 Asia/Shanghai。
- `DeadLetterReplayIntegrationTest`（10）：同键去重 UPSERT、重放成功置 RESOLVED、重放失败不新增死信行只累加 replay_count、额度耗尽转 ABANDONED 后 409、终态不被复活、分页与权限。
- `DashboardWebSocketIntegrationTest`（11）：真实 Tomcat RANDOM_PORT + `StandardWebSocketClient`，握手 401/403、query token 与首帧 auth、认证超时 4002、按设备/主题订阅过滤、三类消息端到端推送、容器空闲超时/文本缓冲参数生效断言；`@MockBean DataSubscriber` 避免共享上下文 clientId 争用。
- ws 包单元（51）+ `WebSocketConfigTest`（7）：会话权限裁剪/订阅语义/背压断开、握手边界、推送分组/队列丢弃/慢会话不阻塞、协议处理器（鉴权/订阅/超限/超时/transportError 清理）、注册表停机清理、事件监听器回滚不推/提交后才推/无事务 fallback、开关只控端点不控线程池、Origin 默认同源、容器参数。
- 驱动新增：`MqttGatewayTest` 2→7（首次连接重试退避/重建/耗尽）、`MqttGatewayIntegrationTest` 2→3（eventTime 上报）。

#### 6.2.2 历史记录：全量测试（2026-12-20，控制指令阶段，当时 94 个测试）
执行命令（2026-12-20 提交 `8dcee35` 前）：
```bash
cd "/c/Users/29307/Desktop/iot-project/iot-platform" && mvn -B -ntp test
cd "/c/Users/29307/Desktop/iot-project/modbus-driver" && mvn -B -ntp test
# UTC 时区专项（验证时间参数不依赖 JVM 默认时区）
cd "/c/Users/29307/Desktop/iot-project/iot-platform" && mvn -B -ntp -Dtest=DeviceCommandIntegrationTest -DargLine="-Duser.timezone=UTC" test
```
前提：Docker Desktop 正在运行；不需要手动启动/初始化本地 MySQL/EMQX/Redis，不读取本地 `application.yaml`。
结果：两个模块均 `BUILD SUCCESS`（EXIT=0），合计 **94 个测试，0 失败、0 错误、0 跳过**（iot-platform 60、modbus-driver 34）；全量运行约 55s（platform）与 21s（driver）。UTC 专项 `DeviceCommandIntegrationTest` 6/6 通过（测试耗时约 39.64s，总耗时约 43.8s）。日志为临时文件，不在仓库；结果与 CI run `50611480374` 一致。

| 模块 | 测试类 | Tests run | Failures | Errors | Skipped |
|---|---|---:|---:|---:|---:|
| iot-platform | `DataSubscriberTest` | 4 | 0 | 0 | 0 |
| iot-platform | `DeviceCommandIntegrationTest` | 6 | 0 | 0 | 0 |
| iot-platform | `DeviceStatusIntegrationTest` | 3 | 0 | 0 | 0 |
| iot-platform | `IotPlatformApplicationTests` | 2 | 0 | 0 | 0 |
| iot-platform | `command.CommandAckIngestorTest` | 3 | 0 | 0 | 0 |
| iot-platform | `ingest.IngestDeviceRegistryTest` | 7 | 0 | 0 | 0 |
| iot-platform | `ingest.IngestMessageValidatorTest` | 6 | 0 | 0 | 0 |
| iot-platform | `ingest.IngestQualityMonitorTest` | 4 | 0 | 0 | 0 |
| iot-platform | `security.SecurityIntegrationTest` | 6 | 0 | 0 | 0 |
| iot-platform | `status.DeviceStatusIngestorTest` | 4 | 0 | 0 | 0 |
| iot-platform | `validation.PointValueValidatorTest` | 7 | 0 | 0 | 0 |
| iot-platform | `validation.TaskCoverageValidatorTest` | 8 | 0 | 0 | 0 |
| **iot-platform 小计** | | **60** | **0** | **0** | **0** |
| modbus-driver | `ModbusDriverApplicationTests` | 3 | 0 | 0 | 0 |
| modbus-driver | `MqttGatewayIntegrationTest` | 2 | 0 | 0 | 0 |
| modbus-driver | `collector.CollectorTaskExecutorTest` | 3 | 0 | 0 | 0 |
| modbus-driver | `collector.CommandHandlerTest` | 10 | 0 | 0 | 0 |
| modbus-driver | `collector.DeviceHealthTrackerTest` | 2 | 0 | 0 | 0 |
| modbus-driver | `collector.HeartbeatPublisherTest` | 1 | 0 | 0 | 0 |
| modbus-driver | `collector.MqttGatewayTest` | 2 | 0 | 0 | 0 |
| modbus-driver | `collector.PointDecoderTest` | 6 | 0 | 0 | 0 |
| modbus-driver | `collector.PointEncoderTest` | 5 | 0 | 0 | 0 |
| **modbus-driver 小计** | | **34** | **0** | **0** | **0** |
| **合计** | | **94** | **0** | **0** | **0** |

当时阶段集成测试覆盖（历史，最新覆盖见 6.2.1）：
- `SecurityIntegrationTest`（6）：配置接口白名单/设备接口鉴权、登录-me-登出、operator 只读不可写、改密使旧 token 失效、审计异步记录成功与失败、admin RBAC CRUD 与缓存失效。
- `DeviceStatusIntegrationTest`（3）：心跳上线/可达性/超时离线、采集器状态时间序与设备下线、禁用/重启用/删除边界。
- `DeviceCommandIntegrationTest`（6）：202 发布与成功 ACK 完成、无 ACK 重试到超时后迟到成功覆盖、可重试失败记录并重试成功、永久失败终止不重试、ACK 状态机忽略陈旧/未知 ACK 及最大次数失败、控制鉴权/校验/查询边界。
- `CommandAckIngestorTest`（3）与 `DeviceStatusIngestorTest`（4）：坏消息丢弃、合并/归一化、队列满恢复。
- `MqttGatewayIntegrationTest`（2）：retained 在线/心跳/优雅关闭；命令在 `command-handler` 线程处理并发布 ACK；`CommandHandlerTest`（10）：单/多寄存器写、去重、永久/可重试错误分类、非法报文丢弃、TTL 过期。

#### 6.2.3 历史记录：全量测试（2026-12-17，Testcontainers 自包含，当时 48 个测试）
执行命令：
- 该轮（CI 同命令验证，2026-12-17 16:33）：两个模块各自 `mvn -B -ntp test`；
- 此前两轮（Testcontainers 提交后，2026-12-17 12:28:10~12:28:52 报告）：两个模块各自 `mvn -B test`。
```bash
cd "/c/Users/29307/Desktop/iot-project/iot-platform" && mvn -B -ntp test
cd "/c/Users/29307/Desktop/iot-project/modbus-driver" && mvn -B -ntp test
```
前提：Docker Desktop 正在运行；不需要手动启动/初始化本地 MySQL 或 EMQX，不读取本地 `application.yaml`。
结果：该轮两个模块均 `BUILD SUCCESS`（EXIT=0），合计 **48 个测试，0 失败、0 错误、0 跳过**（iot-platform 35、modbus-driver 13）；此前两轮同样每轮 48/48。日志在 `/tmp/ci-platform.log`、`/tmp/ci-driver.log` 等临时文件（不属于仓库）。以下为当时的历史结果，已被 6.2.1 取代。

| 模块 | 测试类 | Tests run | Failures | Errors | Skipped |
|---|---|---:|---:|---:|---:|
| iot-platform | `DataSubscriberTest` | 1 | 0 | 0 | 0 |
| iot-platform | `IngestDeviceRegistryTest` | 7 | 0 | 0 | 0 |
| iot-platform | `IngestMessageValidatorTest` | 6 | 0 | 0 | 0 |
| iot-platform | `IngestQualityMonitorTest` | 4 | 0 | 0 | 0 |
| iot-platform | `IotPlatformApplicationTests` | 2 | 0 | 0 | 0 |
| iot-platform | `PointValueValidatorTest` | 7 | 0 | 0 | 0 |
| iot-platform | `TaskCoverageValidatorTest` | 8 | 0 | 0 | 0 |
| **iot-platform 小计** | | **35** | **0** | **0** | **0** |
| modbus-driver | `ModbusDriverApplicationTests` | 2 | 0 | 0 | 0 |
| modbus-driver | `PointDecoderTest` | 6 | 0 | 0 | 0 |
| modbus-driver | `PointEncoderTest` | 5 | 0 | 0 | 0 |
| **modbus-driver 小计** | | **13** | **0** | **0** | **0** |
| **合计** | | **48** | **0** | **0** | **0** |

本次全量运行的关键事实（隔离证据）：
- 平台上下文测试使用 Testcontainers 随机端口：最新一轮（16:33）容器日志 `Container is started (JDBC URL: jdbc:mysql://localhost:14193/iot_platform)`、`MQTT 发布客户端已连接 broker=tcp://localhost:14304`；更早轮次为 `2531`/`2608`，驱动 EMQX 更早轮次为 `2644`；均不是 Compose 的 `3307`/`1883`；激活 profile 为 `test`。
- 驱动配置来自测试桩：`TaskRegistry : 应用采集配置 version=test-empty devices=0 tasks=0 skipped=0`、`CollectorRuntime : 采集驱动启动完成`；测试断言配置桩请求次数 ≥ 1；日志中不再出现对 8080 的访问或 401。
- 容器启动阶段平台约 20 秒、驱动约 11~13 秒（含启动容器与 Spring 上下文）。
- 测试结束后未生成本地 `iot-platform/data`、`iot-platform/target/test-dead-letter`；未改动本地数据库（`my-mysql`）数据；未改动项目容器。
- Maven 退出后数秒内 `docker ps` 可能仍显示随机命名的 `emqx/emqx:6.3.3` 与 `testcontainers-ryuk-*` 容器，约 10 秒内由 Ryuk 自动清理（最新一轮后等待约 12 秒查看，仅剩项目容器 `my-mysql`、`my-emqx`、`my-modbus-sim` 与无关 dify 容器），不要手工删除。
- `modbus-driver` 构建仍输出 `jlibmodbus` 的 `javax.comm:comm` 非致命模型 ERROR（见 9.1），不影响 `BUILD SUCCESS`。

#### 6.2.4 历史记录：全量测试（2026-12-16 15:32，本地基础设施依赖）
执行命令（交接文档提交 `d282b79` 之后执行，两个模块各自全量 `mvn -B test`）：
```bash
cd "/c/Users/29307/Desktop/iot-project/iot-platform" && mvn -B test
cd "/c/Users/29307/Desktop/iot-project/modbus-driver" && mvn -B test
```
结果：两个模块均 `BUILD SUCCESS`（EXIT=0）；合计 **46 个测试，0 失败、0 错误、0 跳过**。测试日志写在临时文件 `/tmp/iot-platform-full-test.log`、`/tmp/modbus-driver-full-test.log`（不属于仓库）。

| 模块 | 测试类 | Tests run | Failures | Errors | Skipped |
|---|---|---:|---:|---:|---:|
| iot-platform | `DataSubscriberTest` | 1 | 0 | 0 | 0 |
| iot-platform | `IngestDeviceRegistryTest` | 7 | 0 | 0 | 0 |
| iot-platform | `IngestMessageValidatorTest` | 6 | 0 | 0 | 0 |
| iot-platform | `IngestQualityMonitorTest` | 4 | 0 | 0 | 0 |
| iot-platform | `IotPlatformApplicationTests` | 1 | 0 | 0 | 0 |
| iot-platform | `PointValueValidatorTest` | 7 | 0 | 0 | 0 |
| iot-platform | `TaskCoverageValidatorTest` | 8 | 0 | 0 | 0 |
| **iot-platform 小计** | | **34** | **0** | **0** | **0** |
| modbus-driver | `ModbusDriverApplicationTests` | 1 | 0 | 0 | 0 |
| modbus-driver | `PointDecoderTest` | 6 | 0 | 0 | 0 |
| modbus-driver | `PointEncoderTest` | 5 | 0 | 0 | 0 |
| **modbus-driver 小计** | | **12** | **0** | **0** | **0** |
| **合计** | | **46** | **0** | **0** | **0** |

本次全量运行的关键事实（历史；该轮依赖本地 MySQL/EMQX 与默认 8080，现已由 Testcontainers 版本取代）：
- `IotPlatformApplicationTests.contextLoads` 本次实际重跑通过（日志时间 15:32:14~15:32:17，日志原文 `Started IotPlatformApplicationTests in 3.417 seconds`）：连接本地 MySQL（`HikariPool-1 - Start completed`）与 EMQX（`MQTT 发布客户端已连接`、`DataSubscriber` 订阅 `device/+/data`）；运行期间无数据拒收/注册表异常日志，未生成 `iot-platform/data` 或死信文件。
- `ModbusDriverApplicationTests.contextLoads` 本次实际重跑通过（日志时间 15:32:25~15:32:27，日志原文 `Started ModbusDriverApplicationTests in 1.556 seconds`）：连接 MQTT 并订阅 `device/+/cmd`；按本地配置请求默认 `config-url=http://localhost:8080/api/collector/config` 时，被 8080 端口上无关项目 `TomShopApplication` 返回 `401 Unauthorized`，`CollectorConfigLoader` 记录 WARN `拉取采集配置失败，保留上一版配置: org.springframework.web.client.HttpClientErrorException$Unauthorized: 401 : ...`，测试仍通过，未调度任何采集任务、未写库。
- 测试进程（PID 44360、41928）随 Maven 结束已退出；8081 端口未监听。
- `modbus-driver` 构建时 Maven 输出非致命模型警告：`[WARNING] The POM for com.intelligt.modbus:jlibmodbus:jar:1.2.9.7 is invalid ...` 及 `[ERROR] 'dependencies.dependency.systemPath' for javax.comm:comm:jar must specify an absolute path but is ${project.basedir}/lib/comm.jar`；这是 jlibmodbus 传递依赖 `javax.comm` 的已知模型问题，不影响 `BUILD SUCCESS`。

#### 6.2.5 历史记录：入库质量阶段 targeted 单元测试（2026-12-16 提交前执行）
执行命令（提交前已完成）：
```bash
cd "/c/Users/29307/Desktop/iot-project/iot-platform"
mvn -q -Dtest=IngestDeviceRegistryTest,IngestMessageValidatorTest,IngestQualityMonitorTest,DataSubscriberTest,PointValueValidatorTest,TaskCoverageValidatorTest test
```
结果：`INGEST_TESTS_OK`。

根据 `target/surefire-reports/` 中 2026-12-16 14:55:41~14:55:43 的报告：
| 测试类 | Tests run | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `DataSubscriberTest` | 1 | 0 | 0 | 0 |
| `IngestDeviceRegistryTest` | 7 | 0 | 0 | 0 |
| `IngestMessageValidatorTest` | 6 | 0 | 0 | 0 |
| `IngestQualityMonitorTest` | 4 | 0 | 0 | 0 |
| `PointValueValidatorTest` | 7 | 0 | 0 | 0 |
| `TaskCoverageValidatorTest` | 8 | 0 | 0 | 0 |
| **合计（本次显式 -Dtest 的 6 类）** | **33** | **0** | **0** | **0** |

说明：上述 33 个测试已包含在 6.2.4 的 46 个全量结果、6.2.3 的 48 个全量结果及 6.2.2 的 94 个全量结果中（现均已并入 6.2.1 的 208 全量）；`IotPlatformApplicationTests` 的旧报告（2026-12-14 15:24:09）已被后续全量运行覆盖。

### 6.3 打包结果（历史记录，最新阶段未重新打包）
此前（入库质量阶段，2026-12-16 及更早）执行：
```bash
cd "/c/Users/29307/Desktop/iot-project/iot-platform"
mvn -q -DskipTests package
```
结果：当时 `PACKAGE_OK`。产物记录：
- `iot-platform/target/iot-platform-0.0.1-SNAPSHOT.jar`（约 29 MB，Dec 16 14:51）；
- `modbus-driver/target/modbus-driver-0.0.1-SNAPSHOT.jar`（约 17 MB，Dec 15 15:42）。
注意：这些 jar 构建于安全/设备状态/控制指令提交之前，不能代表最新代码可运行产物；`mvn test` 只编译到 `target/classes` 与测试类，不会更新可执行 jar。如需本地运行最新版本，应先重新 `mvn -DskipTests package`（会生成未跟踪的 `target/` 产物）。

### 6.4 历史阶段临时 E2E 运行命令（入库质量阶段，已执行后停止）
说明：以下为 2026-12-16 入库质量阶段临时 E2E 的命令，进程均已停止；安全、设备状态、控制指令阶段未对本地完整链路重新做 E2E，仅通过 Testcontainers 集成测试覆盖。
临时平台（端口 8081，日志 `/tmp/iot-quality-platform.log`，实际 Windows PID 27596，现已停止）：
```bash
cd "/c/Users/29307/Desktop/iot-project/iot-platform"
java -Dfile.encoding=UTF-8 -jar target/iot-platform-0.0.1-SNAPSHOT.jar \
  --server.port=8081 \
  --iot.mqtt.subscriber-client-id=iot-platform-quality-sub \
  --iot.mqtt.publisher-client-id-prefix=quality-pub- \
  --iot.ingest.quality.summary-interval-ms=10000 \
  --logging.charset.console=UTF-8 > /tmp/iot-quality-platform.log 2>&1 &
```
临时驱动（日志 `/tmp/iot-quality-driver.log`，实际 Windows PID 31412，现已停止）：
```bash
cd "/c/Users/29307/Desktop/iot-project/modbus-driver"
java -Dfile.encoding=UTF-8 -jar target/modbus-driver-0.0.1-SNAPSHOT.jar \
  --iot.collector.config-url=http://localhost:8081/api/collector/config \
  --iot.collector.refresh-interval-ms=1000 \
  --iot.mqtt.client-id=modbus-driver-quality-verify \
  --logging.charset.console=UTF-8 > /tmp/iot-quality-driver.log 2>&1 &
```
临时 MQTT 注入工具：
- 因 Python 缺少 `paho.mqtt.client`，曾创建 `/tmp/MqttPublish.java`，通过 Paho jar：
  `/g/maven-repo/org/eclipse/paho/org.eclipse.paho.client.mqttv3/1.2.5/org.eclipse.paho.client.mqttv3-1.2.5.jar`
  连接 `tcp://127.0.0.1:1883`，`cleanSession=true`，QoS 1 发布；参数：`topic payload [count] [intervalMs]`；输出 `PUBLISHED topic=... count=...`。
- 该 helper 与 `/tmp/iot-quality-*.log/.pid/.tests.log` 已在清理时删除；新会话需要注入测试报文需重新创建。

数据库查看命令模板：
```bash
docker exec my-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" iot_platform -e "SQL..."' 2>&1 | grep -v "Using a password"
```

停止 Windows Java 进程：
```bash
taskkill //F //PID <日志中真实的 Windows PID>
```
不要使用 MSYS `kill $(cat pid)`。

### 6.5 提交/推送命令（已完成）
```bash
cd "/c/Users/29307/Desktop/iot-project"
# 入库质量阶段：按路径暂存 17 个文件（6 修改 + 11 新增）后
git commit -m "新增入库质量检查"
git push origin main
# 结果：ebc09ea..02fc348  main -> main

# 交接文档提交
git add MIGRATION_HANDOFF_v1.md
git commit -m "新增迁移交接文档"
git push origin main
# 结果：02fc348..d282b79  main -> main

# 交接文档第一次状态更新（仅修改 MIGRATION_HANDOFF_v1.md）
git add MIGRATION_HANDOFF_v1.md
git commit -m "更新迁移交接文档至最新状态"
git push origin main
# 结果：d282b79..726ea02  main -> main

# 本次：Testcontainers 测试基础设施（按 9 个路径暂存：5 修改 + 4 新增）
git commit -m "新增 Testcontainers 测试基础设施"
# 结果：提交 a00348110375c0ddcd23b21d6e46a1b60792e999

# CI 阶段：按路径暂存 2 个文件（1 新增 + 1 修改）
git add .github/workflows/ci.yml README.md
git commit -m "新增 GitHub Actions CI"
# 结果：提交 fe3f0f399b94d4d4e371055751cd21c776037671

# Testcontainers 阶段：文档状态更新（仅修改 MIGRATION_HANDOFF_v1.md）
git add MIGRATION_HANDOFF_v1.md
git commit -m "更新迁移交接文档至最新状态"
git push origin main
# 结果：提交 09a2153，推送 726ea02..09a2153  main -> main

# 本次 CI 阶段：文档状态更新（仅修改 MIGRATION_HANDOFF_v1.md）
git add MIGRATION_HANDOFF_v1.md
git commit -m "更新迁移交接文档至最新状态"
git push origin main
# 结果：提交 f54bacdfd7285706929ae641401fe21483cce1cd（短 SHA f54bacd），推送 09a2153..f54bacd  main -> main（含 fe3f0f3 与 f54bacd）

# 本次 CI 阶段：第二次文档补充（记录 GitHub Actions 首跑通过结果，仅修改 MIGRATION_HANDOFF_v1.md）
git add MIGRATION_HANDOFF_v1.md
git commit -m "更新迁移交接文档至最新状态"
git push origin main
# 结果：f54bacd..<当时文档提交>  main -> main（仅第二次文档提交）

# 2026-12-17 后续：CI 忽略 Markdown、升级 Java 21（已提交并推送）
#   f6baf1d 「CI 忽略纯 Markdown 变更」；bc95e51 「升级 Java 版本至 21」

# 2026-12-18 安全模块（已提交并推送）
#   27dafad 「新增安全模块：Redis Token 鉴权、RBAC 与操作审计」
#   Actions run 50224231357 success

# 2026-12-18 设备在线状态（已提交并推送）
#   2c3c04b 「新增设备在线状态检测：心跳、MQTT 遗嘱与采集健康上报」
#   54cf1af 「修复设备状态时间参数时区不一致导致 CI 失败」
#   Actions run 50245671157 failure（2c3c04b）→ 50259574756 success（54cf1af）

# 2026-12-20 控制指令生命周期（已提交并推送）
#   8dcee35 「新增控制指令生命周期：设备 ACK、超时重试与执行状态查询」
#   推送结果：54cf1af..8dcee35  main -> main；Actions run 50611480374 success

# 2026-12-21 文档更新（beb8b64）后进入平台治理阶段，以下均已提交推送并核对 CI：
#   5d59e68 「feat: 契约冻结 - 统一响应/全列表分页/OpenAPI/指令查询权限拆分」
#     run 50731418062 failure（EMQX 启动竞态，驱动 Connection lost）→ 由 3812d4c 修复
#   3812d4c 「feat: 数据面入库校验与MQTT首次连接重试」 run 50830060947 success
#   9500902 「feat: 入库幂等去重 - eventTime 方案」 run 50975859650 success
#   cd7349c 「refactor: DeadLetterStore 接口抽象与失败域隔离」 run 50985641700 success
#   b622f25 「feat: 完善设备状态历史与指令控制面」
#     run 50994532424 failure（UTC 时区 + 先查后改竞态）→ 由 bc0093c 修复
#   bc0093c 「fix: 原子化设备状态翻转并统一测试时区，修复 CI 历史重复与漏记」 run 51019717256 success
#   b5fa2b3 「新增死信重放与管理接口，死信存储改为 MySQL 表」 run 51054363616 success
#     （自本提交起提交信息不加 feat:/fix: 前缀，用中文动词开头）
#   c8bf315 「新增实时看板 WebSocket 后端推送，含订阅过滤、双鉴权、背压保护与容器超时/停机清理」
#     推送：SSH 443 两次被代理断开后，清代理 HTTPS 成功 b5fa2b3..c8bf315  main -> main
#     run 51257098561 success（platform 168/168、driver 40/40）

# 推送通道（本机代理环境，2026-12-23 实测）：
#   首选 ssh://git@ssh.github.com:443/changmenhaihu/IOT_lhy.git（可能连续被断开）
#   备选（可靠）：
unset HTTP_PROXY HTTPS_PROXY http_proxy https_proxy ALL_PROXY all_proxy
git -c http.proxy= -c https.proxy= push origin main:main
git -c http.proxy= -c https.proxy= fetch origin   # 刷新 origin/main

# 本次：交接文档更新至最新状态（仅修改 MIGRATION_HANDOFF_v1.md）
git add MIGRATION_HANDOFF_v1.md
git commit -m "更新迁移交接文档至最新状态"
git push origin main
# 结果：c8bf315..<本次文档提交短 SHA>  main -> main；纯 Markdown 提交不触发 CI
```

## 7. 当前状态：能运行什么、不能运行什么、已知报错

### 7.1 当前运行状态（2026-12-23 文档更新时核对）
- 代码仓库：分支 `main` 跟踪 `origin/main`；已推送最新代码提交 `c8bf315`；本次文档提交位于 `c8bf315` 之上。提交前工作区仅 `MIGRATION_HANDOFF_v1.md` 修改；推送后 `git status -sb` 预期干净且 `git rev-list --left-right --count origin/main...HEAD` 为 `0 0`（以实际命令复核为准）。
- Docker：Docker Desktop 已运行（本轮 Testcontainers 全量回归正常）；`my-modbus-sim` 运行中（Up 42 minutes）；`my-mysql`、`my-emqx` 已退出 4 天；`my-redis` 未运行；无关 dify `docker-*` 容器 16 个运行中，均不要操作。
- 端口：`3306` 监听（PID 9372，非本项目服务）；`127.0.0.1:6379` 监听（本机 `redis-server`，PID 7256，禁止停止）；`1502/1883/18083/3307/6380/8080/8081` 未见监听（`my-modbus-sim` 运行中但本轮未观察到 1502 映射监听，手工 E2E 前重新核对）。
- 临时平台/驱动进程：无运行中的本项目临时进程；Testcontainers/Ryuk 残留由自动清理处理。
- 最新测试：2026-12-23 全量 **208/208**（platform 168、driver 40）通过；未改动本地数据库（容器化 Testcontainers 测试独立运行）。
- GitHub Actions：最新 run `51257098561`（head `c8bf315`）`success`（platform 1m38s、driver 51s）。历史失败 `50731418062`（`5d59e68`，EMQX 启动竞态）由 `3812d4c` 修复、`50994532424`（`b622f25`，UTC 时区+竞态）由 `bc0093c` 修复、`50245671157`（`2c3c04b`）由 `54cf1af` 修复，均已翻篇。
- 未验证事项：平台治理与看板阶段未在本地 Compose MySQL/EMQX/Redis 上启动完整平台+驱动链路做手工 E2E；本地已有库是否已执行 `sql/03`–`09` 脚本未核对（`my-mysql` 当前停止）；看板未做真实浏览器前端联调（仅后端集成测试，前端本就不在范围）。

### 7.2 本地数据库状态（最近一次核对为 2026-12-16 停写前；2026-12-23 未重新查询）
- 当前状态（2026-12-23）：`my-mysql` 容器已退出，未查询本地库；平台治理/看板阶段未修改本地数据库。旧库若要运行最新代码，需启动 `my-mysql` 后补执行 `sql/03_security.sql`（若尚无安全表）、`04_device_status.sql`、`05_command.sql`、`06_contract.sql`、`07_dedup_event_time.sql`、`08_device_status_history.sql`、`09_dead_letter.sql`（04–09 幂等），并确认端口/密码与本地 `application.yaml`（未读取）一致。**特别注意 `07` 会给 `device_data` 加 NOT NULL `event_time` 列与唯一键，存量行按 id 派生回填，执行前建议确认行数与备份策略。**
- 历史核对（2026-12-16 停写前只读查询，仅反映当时 2 个 SQL 脚本对应的旧结构，不包含之后新增的 `sys_*`、`collector_status`、`device_command` 表与 `device` 状态列）：
表结构与数据状态未修改；临时测试点位 `verify-temp` 已删除，合成测试值已清理：
- `device`：
  - `sim-01`，`enabled=1`。
- `device_point`：
  - `sim-01 / value`：`register_address=0`、`register_count=1`、`writable=1`、`enabled=1`。
- `collection_task`：
  - `id=1`，`sim-01-holding-0-10`，`start_address=0`、`register_count=10`、`poll_interval_ms=1000`、`enabled=1`。
- `device_data`：
  - `sim-01 / value`：548 行，`max(id)=625`；
  - `sim-01 / humidity`：1 行，`max(id)=259`（旧数据）；
  - `sim-02 / temperature`：1 行，`max(id)=258`（旧数据）。
- `iot-platform/data` 目录当前不存在，因此没有 `data/dead-letter` 文件；这是“未发生死信”的正常结果，不是缺失配置。

### 7.3 E2E 验证结果（2026-12-16 入库质量阶段历史记录，提交前已完成；最新阶段未重做）
1. 基线：临时驱动启动后 `sim-01/value` 周期采集入库，API `GET /api/devices/sim-01/data?pointKey=value&limit=3` 返回最新数据；平台汇总日志出现 `入库质量汇总 accepted=10 rejected=0 details=none`。
2. 非法报文直发（未产生新行）：
   - `device/ghost-01/data` + `{"deviceId":"ghost-01","pointKey":"value","value":123}` → `UNKNOWN_DEVICE`；
   - `device/sim-01/data` + `{"deviceId":"sim-01","pointKey":"nope","value":123}` → `UNKNOWN_POINT`；
   - `device/sim-01/data` + `{"deviceId":"sim-02","pointKey":"value","value":123}` → `DEVICE_MISMATCH`（`deviceId=sim-02 topicDeviceId=sim-01`）；
   - `device/sim-01/data` + `{bad` → `INVALID_JSON`；
   - `device/sim-01/data` + `{"pointKey":"value","value":123}` → `INVALID_DEVICE_ID`。
   日志格式与代码一致，例如：
   `入库数据被拒绝 reason=UNKNOWN_DEVICE deviceId=ghost-01 pointKey=value topicDeviceId=ghost-01 value=123.0 suppressed=0`。
   DB 查询：`ghost-01` 行数 0、`nope` 行数 0、`sim-02` 在 `id>450` 无新行；死信目录未生成。
3. 临时点位 `verify-temp` 生命周期：
   - `POST /api/devices/sim-01/points` 创建，约 20ms 后注册表日志 `入库质量注册表已更新 devices=1 points=2`；驱动热更新任务点位 `points=2`；
   - 直发值 `777` 被接受并入库（API/DB 可查）；
   - `PUT .../points/verify-temp` 设置 `enabled=false` 后，注册表再次更新，驱动任务回到 `points=1`；直发 `778` 被拒绝，`device_data` 中 `metric_value=778` 行数 0（期间驱动在途消息触发一条 `POINT_DISABLED`、`value=0.0` WARN；`778` 同键被节流）；
   - 重新启用后直发 `779` 入库；
   - `DELETE .../points/verify-temp` 返回 `204`，删除前历史数据仍可查询（共 19 行 `verify-temp`，包含 777/779，不含 780）；删除后直发 `780` 被 `UNKNOWN_POINT` 拒绝，`metric_value=780` 行数 0。
4. 设备禁用/恢复：
   - `PUT /api/devices/sim-01`（通过 Python urllib 以 UTF-8 回写，保留中文 `deviceName`/`description`）设置 `enabled=false`；注册表刷新；驱动日志出现 `应用采集配置 version=4f53cda18c2baa0c devices=0 tasks=0 skipped=0`；
   - 直发值 `556` 被 `DEVICE_DISABLED` 拒绝，DB 中 `556` 行数 0；在途驱动值 `0` 触发 `DEVICE_DISABLED` WARN；
   - 重新启用后驱动恢复 `version=c40dd65b0fedf7fb devices=1 tasks=1 skipped=0`，直发 `557` 入库。
5. 日志节流与汇总：
   - 连续 20 条未知点位 `flood`（同设备/点位/原因）只输出 1 条 WARN，`suppressed=0`；
   - 汇总日志：`入库质量汇总 accepted=12 rejected=20 details=UNKNOWN_POINT=20`；
   - 60 秒后再发第 21 条，输出 `reason=UNKNOWN_POINT ... pointKey=flood ... suppressed=19`；下一次汇总 `accepted=0 rejected=1 details=UNKNOWN_POINT=1`；
   - `flood` 在 `device_data` 行数 0。
6. `pointKey` 兼容回落：
   - 发送 `{"deviceId":"sim-01","value":558}` 与 `{"deviceId":"sim-01","pointKey":"   ","value":559}`，均入库到 `point_key='value'`，证明缺失/空白 `pointKey` 回退 `value` 已生效。
7. 清理：
   - 删除 `verify-temp` 历史行以及 `sim-01/value` 合成测试值 `555,557,558,559`，共删除 23 行（19 条 verify-temp + 4 条合成 value）；
   - 停止临时驱动（Windows PID 31412）和临时平台（Windows PID 27596）；
   - 未停止 Docker 容器；未清理原有历史数据 `sim-01/humidity`、`sim-02/temperature`。
8. 未进行破坏性 E2E 的项目：
   - `REGISTRY_UNAVAILABLE`（需要让 MySQL 不可用，未做，仅由 `IngestDeviceRegistryTest.lookupFailureIsRejectedWithoutNegativeCaching` 覆盖）；
   - 负缓存 TTL/刷新清理（由单元测试覆盖，未用真实数据库停写实测）；
   - 死信写入（当前阶段 E2E 未制造持久化失败，死信目录为空）。

### 7.4 已知报错/异常汇总
- 当前代码无已知编译/运行错误（本地最新测试 208/208、CI run `51257098561` 均通过）。
- 历史 CI 失败（均已修复翻篇）：
  - run `50245671157`（head `2c3c04b`）：JVM 默认 UTC 时区下 `Timestamp.valueOf(LocalDateTime)` 与数据库 `Asia/Shanghai` 会话错位；`54cf1af` 修复为显式 `value.atZone(Asia/Shanghai).toInstant()`。
  - run `50731418062`（head `5d59e68`）：驱动上下文启动 `MqttException: Connection lost`（`EOFException`），EMQX 容器端口已监听但 MQTT 协议栈未就绪；`3812d4c` 增加首次连接指数退避重试修复。
  - run `50994532424`（head `b622f25`）：`DeviceStatusHistoryIntegrationTest` 历史重复（Expected size 1 but was 3）与分页计数（expected 3 but was 2），UTC 时区错位 + 先查后改并发窗口；`bc0093c` 以 `FOR UPDATE` 行锁 + 逐行条件 UPDATE + 测试统一上海时区修复。
- 开发期揪出并修复的缺陷（详见 9.1）：`@ConditionalOnProperty` 连带移除推送线程池 Bean、`SessionLimitExceededException` 逃逸原 catch、原生容器工厂在 MockMvc 模拟容器下炸上下文。
- Testcontainers 阶段失败（1.19.8 与 Docker 29 不兼容、`withInitScript` 多脚本只执行最后一个；Redis 容器未加入前的本地 Redis 依赖）均已解决，详见 9.1。
- 历史问题详见第 9 节：`curl` 中文 JSON 400、`quantity` 列不存在、死信目录不存在均为已解决/预期情况；jlibmodbus 的 `javax.comm:comm` 模型 ERROR 仍为非致命告警。
- 环境提示：Docker Desktop 必须运行，否则 Testcontainers 失败；当前 `my-mysql`/`my-emqx` 已停止，若做手工 E2E 需先经用户确认启动并补齐 SQL 脚本（03–09）；本机 6379 Redis 不要停止，Compose Redis 映射 6380。

## 8. 已确认事实与关键决策

### 8.1 已确认代码事实
- 【代码事实】`DataSubscriber` 订阅 4 个主题并静态校验提取主题中的设备/采集器 ID，分别路由到 `DeviceDataService.onMessage`、`DeviceStatusIngestor.onHeartbeat/onCollectorStatus`、`CommandAckIngestor.onAck`；`@PreDestroy shutdown()` 关闭 MQTT client。
- 【代码事实】`DeviceDataServiceImpl.onMessage` 在入队前调用 `IngestMessageValidator`；拒绝只调 `IngestQualityMonitor.recordRejected` 并返回，不入队、不写 DB、不写死信；通过才计数并入队。
- 【代码事实】校验覆盖：JSON 合法性、非空 `deviceId`、主题/报文 `deviceId` 一致、设备存在且启用、点位存在且启用；缺失/空白 `pointKey` 为 `value`。
- 【代码事实】`IngestDeviceRegistry` 使用不可变 `volatile Snapshot`，读路径 `check()` 不查 DB；启动刷新、30 秒调度刷新、管理接口提交后事件刷新；快照未命中才回源 DB；TTL 5s 负缓存，最多 10,000 条，刷新或溢出清空；回源异常 fail-closed 返回 `REGISTRY_UNAVAILABLE` 且不缓存。
- 【代码事实】设备/点位增删改的实际方法发布 `DeviceConfigChangedEvent`，任务增删改不发布；`@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)` 触发刷新；禁用设备时调用 `deviceStatusService.markDisabled`；更新设备不覆盖在线状态字段。
- 【代码事实】`IngestQualityMonitor` 按原因计数；WARN 60 秒节流，输出 `suppressed`；汇总 60 秒间隔按增量输出，空闲不输出。
- 【代码事实】安全模块（`27dafad`，后续演进见契约冻结/看板小节）：`sql/03_security.sql` 新增 6 张 `sys_*` 表、29 项权限（现经 `06`/`09` 扩至 32）、`admin`（全权限）/`operator`（初始 5 项，`5d59e68` 补授 `command:query` 后 6 项）；Redis 不透明 Token + 滑动 TTL + 权限缓存；`AuthFilter` 初始白名单 `POST /api/auth/login`、`GET /api/collector/config`（`5d59e68`/`c8bf315` 扩展文档与 WS 握手 GET，见 5.2），401/503 语义；`@RequirePerm` 403；BCrypt；`@OperateLog` + `AuditLogAsyncWriter` 异步记 `sys_operate_log`（`log_id` 唯一幂等、参数/结果截断 4000、异常截断 1000、403/登录失败不记）；`GET /api/audit/logs` 需 `log:view`；改密/禁用等执行 token 吊销与权限缓存失效。
- 【代码事实】设备在线状态（`2c3c04b` + `54cf1af`）：driver `HeartbeatPublisher` 默认每 10s 发 `device/{deviceId}/heartbeat`，`DeviceHealthTracker` 维护可达性/最后成功采集时间；`MqttGateway` 连接/重连发布 retained `ONLINE/CONNECTED`，LWT `OFFLINE/LWT`，优雅关闭 `OFFLINE/SHUTDOWN`；platform `DeviceStatusIngestor` 合并每设备最新心跳入有界队列、单线程批量 `200` 消费，`DeviceStatusServiceImpl` 用条件 SQL 更新在线/可达/离线（`HEARTBEAT_TIMEOUT/LWT/SHUTDOWN/COLLECTOR_OFFLINE/DISABLED`），`collector_status` 按 `status_time` 防陈旧覆盖，禁用立即离线、重启用需禁用后新心跳；心跳超时默认 30000ms、扫描 5000ms；`toTimestamp` 显式 `Asia/Shanghai`。
- 【代码事实】控制指令生命周期（`8dcee35`）：`POST /api/devices/{deviceId}/points/{pointKey}/control` 需 `control:execute`，校验设备/点位启用、可写、任务覆盖、值合法、发布器连接，预插 `device_command`（`SENT`、`attempt=1`、`expires_at=now+ackTimeout*maxAttempts+5000`）后发布 `device/{deviceId}/cmd`，返回 202；定时扫描（默认 1000ms、批量 100）CAS 重试或达最大次数置 `TIMEOUT/ACK_TIMEOUT`；ACK 有界队列（1000）+ 单线程消费，`SUCCESS` 终态、可重试失败保持 `SENT` 重试、不可重试/达最大次 `FAILED`，`TIMEOUT` 后迟到 ACK 覆盖结果并 `late_ack=1`、保留 `timeout_at`（`SUCCESS` 不校验 attempt，`FAILED` 要求 `event.attempt==currentAttempt`）；`GET /api/commands/{commandId}` 查询状态；默认 `ackTimeoutMs=5000/maxAttempts=3/scanIntervalMs=1000/ackQueueCapacity=1000`；driver `CommandHandler` 在单线程 `command-handler` 处理（队列 100、AbortPolicy），按 `commandId` 缓存成功与确定性永久失败（TTL 默认 120000ms、上限 4096），可重试错误不缓存，错误码 `COMMAND_EXPIRED/POINT_NOT_FOUND/POINT_READONLY/INVALID_VALUE/DEVICE_UNREACHABLE/CHANNEL_BUSY/MODBUS_IO_ERROR/MODBUS_PROTOCOL_ERROR/INTERNAL_ERROR`。
- 【代码事实】SQL 脚本共 9 个（`schema.sql`、`02_device_task.sql`、`03_security.sql`、`04_device_status.sql`、`05_command.sql`、`06_contract.sql`、`07_dedup_event_time.sql`、`08_device_status_history.sql`、`09_dead_letter.sql`），均被平台 Testcontainers 初始化挂载；`04`–`09` 幂等。
- 【代码事实】契约冻结（`5d59e68`）：`GlobalResponseAdvice` 统一包裹 `ApiResponse{code:0,message:"ok",data,timestamp}`，排除 collector config/文档路径/String/ApiError；全列表接口 `PageRequest`（默认 1/20，size≤100）→`PageResult`；springdoc 2.6.0 OpenAPI/Swagger GET 白名单；`command:query` 从 `control:execute` 拆分，operator 补授。
- 【代码事实】数据面（`3812d4c`/`9500902`/`cd7349c`）：value 校验新增 `VALUE_MISSING`/`VALUE_NOT_FINITE`（共 10 拒绝原因）；驱动 MQTT 首次连接指数退避重试（5 次、500ms→5s，重建客户端）；`device_data` 唯一键 `(device_id,point_key,event_time)` + `INSERT ... ON DUPLICATE KEY UPDATE id=id` 幂等，eventTime 缺失/非法回退接收时间，存量 NULL 按 `1970-01-01 + id 秒` 回填；`DeadLetterStore` 接口 + `DeadLetterRecord` + `DeadLetterErrorType`，`JsonlDeadLetterStore` 为降级实现。
- 【代码事实】控制面（`b622f25`/`bc0093c`）：`device_status_history` 仅 online 真正翻转写入；状态目标查询 `ORDER BY device_id FOR UPDATE` 行锁 + 逐行条件 UPDATE 仅 `updated>0` 写历史 + 事务回滚；指令列表/取消（仅 SENT）/人工重试（新建指令）；`offline-policy` lenient/strict；ACK/心跳队列丢弃计数监控。
- 【代码事实】死信治理（`b5fa2b3`）：`MysqlDeadLetterStore`（@Primary）同键 UPSERT 不改写 status/replay_count（终态不复活），写表失败降级 JSONL；重放独立事务直接幂等单行插入不进内存队列；`WHERE status='PENDING' AND replay_count < max` 原子抢额度；失败只累加 replay_count 不产生新死信；达 `max-replay-attempts=5` 转 ABANDONED 后 409；权限 `deadletter:view/replay`，admin 32 项。
- 【代码事实】实时看板（`c8bf315`）：`/ws/dashboard` 原生 WebSocket（无 STOMP/SockJS）；三类业务消息按 `data:view`/`device:view`/`command:query` 裁剪，不新增权限种子；query token 握手鉴权 + 首帧 auth（4001/4002/4003）；业务只发领域事件，`AFTER_COMMIT(fallbackExecution=true)` 桥接独立推送线程池（队列满丢弃计数不回压）；`ConcurrentWebSocketSessionDecorator` 背压 TERMINATE；容器空闲超时 120s/文本缓冲 8KB（Lenient 守卫工厂）；`@PreDestroy` 1001 关闭全部会话；Origin 默认仅同源；**开关只控端点注册，推送线程池始终注册**；单实例进程内广播、断线不补发。
- 【代码事实】环境与依赖：Java 21（`bc95e51`）；两个 `pom.xml` `testcontainers.version=1.21.4`；平台新增 Redis/AOP/spring-security-crypto/MyBatis-Plus 3.5.9/jsqlparser/MapStruct 1.6.3 依赖；driver 新增 Paho/Testcontainers 测试依赖。
- 【代码事实】当前仓库状态（2026-12-23 文档更新时）：
  - 分支 `main` 跟踪 `origin/main`，最新代码提交 `c8bf315`，其前为 `b5fa2b3`、`bc0093c`、`b622f25`、`cd7349c`、`9500902`、`3812d4c`、`5d59e68`、`beb8b64`（文档）、`8dcee35`；本地与远端同步（`0 0`），本次文档更新提交位于 `c8bf315` 之上（SHA 以 `git log -1` 为准）；
  - 全量测试最新一轮 2026-12-23：**208/208** 通过（iot-platform 168、modbus-driver 40）；详见 6.2.1；历史 94/94 轮见 6.2.2；
  - GitHub Actions：最新 run `51257098561`（head `c8bf315`）success；`5d59e68`/`b622f25` 曾 failure 已分别由 `3812d4c`/`bc0093c` 修复；`paths-ignore: '**.md'` 使纯文档提交不触发 CI；
  - 当前 Docker：`my-modbus-sim` 运行中；`my-mysql`、`my-emqx` 已退出 4 天；`my-redis` 未运行；本地 6379 `redis-server` 运行中（禁止停止）；无关 dify 容器 16 个运行中；
  - 当前本地端口：`3306`（非本项目）、`127.0.0.1:6379` 监听；`1502/1883/18083/3307/6380/8080/8081` 未监听；
  - 本地数据库未在 2026-12-16 之后重新核对，`my-mysql` 当前停止；平台治理/看板阶段未做本地完整链路 E2E，覆盖来自 Testcontainers 集成测试与单元测试。

### 8.2 已做决策及理由（对话意图/预览确认）
- **校验前置到入队前**：避免非法/未知数据占用 `ConcurrentLinkedQueue` 容量、污染 `device_data`，并保证质量拒绝不进死信；死信仅用于“数据已通过质量检查但持久化失败、可重放”的场景。
- **内存不可变快照 + 事件刷新**：MQTT 回调热路径不逐条查 DB；管理接口变更通过事务提交后事件立即刷新，减少 30 秒定时刷新窗口对入库校验的影响；`refresh()` 失败保留旧快照，避免 DB 抖动导致全量误拒。
- **回源 + 短负缓存**：快照未命中时回源一次以容忍尚未进入快照的合法实体；未知/禁用实体进入 5 秒短负缓存，防止异常设备号持续打 DB；缓存上限 10,000，超限直接清空以控制内存。
- **fail-closed**：回源查询异常返回 `REGISTRY_UNAVAILABLE` 且不写负缓存，宁可暂拒也不放行未确认实体；该原因在日志和汇总中可见。
- **`pointKey` 缺失/空白回退 `value`**：保持既有旧报文/旧驱动兼容性。
- **只在接收时校验**：不回溯删除已入队数据；删除设备/点位不删除历史数据，使用历史数据保留语义而非 FK 级联清理。
- **节流日志 + 汇总**：按 `(reason, deviceId, pointKey)` 60 秒节流，避免异常设备打爆日志；60 秒汇总按原因输出增量，便于观察质量但不刷屏。
- **之前阶段已经确定的策略**：连接故障整批回队指数退避不消耗单条重试次数；数据故障逐条隔离，单条最多 3 次后写本地 JSONL 死信；有界队列淘汰最旧记录；批量插入由 `TransactionTemplate` 包裹。
- **控制校验顺序（历史，已由 ACK 生命周期扩展）**：先做静态存在/启用/可写/覆盖校验，再做数值范围换算校验；平台与驱动双重校验。`8dcee35` 后接口返回 202 仅表示指令已接受并持久化/发布，不代表设备执行成功，执行结果通过 ACK 与查询接口追踪。
- **优雅关闭**：驱动先停配置加载/调度线程池/MQTT，再关闭 Modbus 连接；关闭连接获取锁采用限时 `tryLock`，超时记录日志并放弃，防止被网络阻塞的采集线程拖死关闭流程。
- **先做 Testcontainers 再考虑 CI/后续集成测试**（用户选中“从 Testcontainers 开始”）：让上下文测试不依赖本机 MySQL/EMQX 和 8080 状态，为后面的 CI 与 ACK/安全集成测试打基础。
- **Testcontainers 版本覆盖为 1.21.4**：Spring Boot 3.3.5 默认管理 1.19.8，与 Docker 29（最低 API 1.40）不兼容；在两个 `pom.xml` 用 `<testcontainers.version>1.21.4</testcontainers.version>` 覆盖，不升级 Spring Boot。
- **SQL 脚本通过 `/docker-entrypoint-initdb.d/` 初始化**：`withInitScript` 多次调用只执行最后一个脚本导致 `device_data` 表不存在；改为 `MountableFile` 分别复制为 `01_schema.sql`、`02_device_task.sql`，并用 Maven `<testResources>` 把仓库 `sql/` 复制到测试 classpath 的 `db/`，复用同一份脚本。
- **测试配置副本命名为 `application-test.yaml`**：`.gitignore` 忽略 `**/application.yaml` 与 `**/application.yml`，命名成 `application-test.yaml` 才能入库且不影响本地配置。
- **EMQX 镜像固定为 `emqx/emqx:6.3.3`**：与本机 `my-emqx` 实际版本一致，避免 `latest` 漂移；只暴露 1883 并等待端口就绪，不映射 Dashboard 端口。
- **驱动上下文测试使用 JDK `HttpServer` 配置桩**：绑定 `127.0.0.1:0` 返回空 `CollectorConfigResponse`，避免访问被无关项目占用的 8080；可断言请求计数 ≥ 1，证明驱动确实拉取了配置。
- **静态单例容器 + 随机端口 + Ryuk**：每个测试 JVM 只启动一次容器；不映射固定端口、不使用 Compose 命名卷，因此与本地基础设施并行不冲突；清理交给 Ryuk，不手工 `docker rm`。
- **CI 平台选 GitHub Actions + `ubuntu-latest`**：仓库托管在 GitHub；Linux runner 预装 Docker，可直接运行 Testcontainers（MySQL / EMQX），无需 service 容器、Compose 或 Windows runner。
- **CI 使用 Temurin 17 而非本机 21（已被 `bc95e51` 取代）**：最初与 `pom.xml` 的 `java.version=17` 一致；`bc95e51` 已将两个 `pom.xml` 与 CI 一并升级为 Java 21，当前 CI 使用 Temurin 21。
- **CI 采用两模块矩阵**：`iot-platform` 与 `modbus-driver` 并行、`fail-fast: false`，状态检查清晰（`test (iot-platform)` / `test (modbus-driver)`），每个 job 独立拉取/启动自己的测试容器。
- **CI 命令与本地一致**：`mvn -B -ntp test`，与 README 的测试命令及本地验证保持一致；不引入 Maven Wrapper 等额外文件。
- **CI 失败留证与防卡死**：失败时上传 `target/surefire-reports/` artifact；`timeout-minutes: 20` 防止容器启动卡住；`concurrency` 自动取消同分支旧运行；`permissions: contents: read` 最小权限。
- **CI 触发范围不设 paths 过滤（已被 `f6baf1d` 更新）**：最初 push/PR 到 `main` 与手动触发都运行；`f6baf1d` 增加 `paths-ignore: ['**.md']`，纯 Markdown 文档提交不再触发 CI，代码/配置提交仍触发。
- **交接文档维护节奏（讨论中，尚未定论）**：用户提出“多轮对话后再生成交接文档，还是每轮对话后都更新交接文档”的讨论；此前惯例是每个阶段完成后由用户要求“更新交接文档并提交推送”，是否改为固定节奏需用户决定（见 11）。
- **安全模块采用 Redis 不透明 Token 而非 JWT**（`27dafad`）：登录发随机 UUID token 存 Redis，服务端可即时吊销（登出/改密/禁用/权限变更 `kickOutAll` 或清缓存），滑动 TTL；权限缓存减少每次请求查库，鉴权用轻量 `AuthFilter` + `PermissionInterceptor` + `@RequirePerm`，未引入完整 Spring Security 过滤器链；BCrypt 仅使用 `spring-security-crypto`。
- **前后端统一错误语义与审计边界**：缺失/无效 token 返回 401，Redis 不可用返回 503（鉴权不可用时不放行）；权限不足 403；403 与登录失败不入操作审计；审计异步写入 + `CallerRunsPolicy` 防丢、`log_id` 唯一键幂等、字段截断控制行大小；未做审计日志归档清理。
- **设备状态采用驱动侧心跳 + MQTT retained 采集器状态**：LWT 只能覆盖采集器进程异常，因此驱动周期性上报每设备 `modbusReachable/lastCollectSuccessAt`；平台心跳先按设备合并去重再批量条件 SQL 更新，防止 MQTT 突发流量放大数据库写；`collector_status` 独立表按 `status_time` 丢弃陈旧状态；禁用设备立即离线且重启用需收到禁用后的新心跳，避免用旧心跳把禁用设备误标在线；心跳超时离线由定时扫描产生。
- **设备状态时间参数显式 `Asia/Shanghai`**：`DeviceStatusServiceImpl.toTimestamp` 与 `DeviceCommandServiceImpl.toTimestamp` 均使用 `value.atZone(ZoneId.of("Asia/Shanghai")).toInstant()`，不依赖 JVM 默认时区；这是 CI 失败 `50245671157` 的直接修复结论。
- **控制指令采用“预插库 + MQTT 发布 + ACK 有界异步消费 + 定时扫描”**（`8dcee35`，用户确认的方案）：`POST` 返回 202 并携带 `commandId`；先落库 `SENT` 再发布，首发布失败仍保留待扫描补发；到期扫描用 CAS 递增 attempt 或置 `TIMEOUT/ACK_TIMEOUT`（`expiresAt = now + ackTimeout*maxAttempts + 5000` 留宽限）；可重试失败保留 `SENT` 记录错误、不可重试或达最大次数置 `FAILED`；`TIMEOUT` 后匹配 attempt 的迟到 ACK 覆盖真实结果并标记 `lateAck=1`、保留 `timeoutAt`；终态/未知/设备不匹配/不匹配 attempt 的失败 ACK 忽略；ACK 队列满丢弃并节流 WARN。
- **驱动侧控制指令单线程有界处理 + 确定性失败去重缓存**：`command-handler` 单线程 + 队列 100 + `AbortPolicy` 满则 WARN 丢弃；对 `SUCCESS` 和确定性永久失败（过期/点位不存在/只读/非法值）按 `commandId` 缓存并返回缓存结果（不重复写 Modbus），TTL 120s、上限 4096；可重试失败不缓存以允许平台重试真正重执行；非确定性错误返回 `MODBUS_PROTOCOL_ERROR/INTERNAL_ERROR` 不缓存。
- **驱动关闭顺序兼顾指令排空与在线状态优雅下线**：先停配置加载/调度/心跳，再关闭 MQTT Gateway（排空命令线程池、发布 retained `OFFLINE/SHUTDOWN`、断开），最后关闭 Modbus 连接；`MqttGateway` 进程内状态时间戳固定 `statusEpochMs`，仅优雅关闭使用当前时间。
- **驱动进程健康与设备可达性分离**：采集器连接状态由 retained collector status 表示；设备级 `modbusReachable` 来自采集成功/失败与心跳，不把“采集器在线”等同于“设备可达”。
- **Java 21 升级**（`bc95e51`）：两个 `pom.xml` 与 CI 一并升至 21，与本机 Temurin 21 和 LTS 路线一致。
- **CI 集成测试数据库初始化覆盖全部 9 个 SQL 脚本**：`AbstractIntegrationTest` 顺序挂载 `01..09`，新模块依赖的 `sys_*`、`collector_status`、`device_command`、`command:query`/`deadletter:*` 权限、`event_time` 唯一键、`device_status_history`、`device_data_dead_letter` 在测试库中自动就绪，保证新集成测试自包含。
- **契约冻结先于功能扩展**（`5d59e68`，用户确认）：统一成功响应/分页/错误体与 OpenAPI 先定契约，后续模块（死信/看板）直接遵循；指令查询权限 `command:query` 与下发 `control:execute` 分离，operator 补授查询，最小权限。
- **幂等键选 `eventTime` 而非 `+seq`**（`9500902`，用户讨论后确认）：驱动采集时刻天然唯一且重投不变，无需驱动维护序列号；存量 NULL 用 `1970-01-01 + id 秒` 派生回填保证互异（不用 received_at+id 秒，避免恰好碰撞导致唯一索引创建失败）；缺失/非法 eventTime 回退接收时间，不拒收旧报文。
- **MQTT 首次连接重试只作用于启动**（`3812d4c`）：容忍 Broker 容器端口已监听但协议栈未就绪的竞态（CI run `50731418062` 的直接修复）；每次重试重建客户端隔离半连接状态；建连后断线仍交给 Paho automaticReconnect，不重复造轮子。
- **状态翻转原子化用行锁而非先查后改**（`bc0093c`，CI 失败 `50994532424` 的修复结论）：目标查询 `ORDER BY device_id FOR UPDATE` 固定加锁顺序防死锁，逐行条件 UPDATE 且仅 `updated>0` 才写历史，事务异常回滚；测试时间统一 Asia/Shanghai 并避开扫描窗口——UTC 环境先查后改会产生重复历史与漏记。
- **死信防循环四层设计**（`b5fa2b3`，用户明确要求“避免死信循环入队”）：唯一键原地 UPSERT（不改写 status/replay_count，终态不复活）→ 重放独立事务不进内存队列（不触发 QUEUE_OVERFLOW 二次死信）→ 失败只累加当前行 replay_count 不调 write → 达上限 ABANDONED 终态拒绝重放；重放前条件更新原子抢额度防并发超额。
- **死信主存储 MySQL + JSONL 降级**：写表失败降级追加 JSONL 保证数据库故障期间死信不丢；降级文件暂无自动导回工具（已知限制，需人工处理）。
- **看板用原生 WebSocket 而非 STOMP/SockJS**（`c8bf315`，用户确认）：模块简单、协议自控；下行统一信封、上行 auth/subscribe/unsubscribe/ping；不引入消息代理依赖。
- **看板推送与业务解耦**：业务只发领域事件，`AFTER_COMMIT(fallbackExecution=true)` 保证回滚不推、无事务照常；监听器只入队不做网络 IO；独立线程池队列满丢弃计数，绝不回压 MQTT 回调与入库 flush；一次 flush 一条批量事件而非每点一条。
- **看板权限复用不新增种子**：主题绑定既有 `data:view`/`device:view`/`command:query`（实时数据用 data:view 与 REST 数据查询对齐，粒度比审查建议的 device:view 更细，属有意对齐）；会话 60s 周期复核使权限收窄即时生效。
- **看板背压与慢客户端**：`ConcurrentWebSocketSessionDecorator`（10s/512KB，TERMINATE）串行化发送并超限断开，不阻塞其他会话；`SessionLimitExceededException` 继承 RuntimeException 必须显式捕获（新测试揪出的真实缺陷）。
- **WS 开关只控端点注册**：推送线程池 Bean 无条件注册，否则 `enabled=false` 时无条件的 `DashboardPushService` 缺 Bean 启动失败；容器参数用 Lenient 守卫工厂，MockMvc 模拟容器无 `ServerContainer` 属性时跳过（原生工厂会炸掉全部共享上下文测试）。
- **Origin 默认收紧为仅同源**：`allowed-origins` 默认空数组，跨域前端需显式白名单，`"*"` 仅限开发；生产建议 HTTPS/wss，token 落 URL 敏感场景用首帧 auth。
- **提交信息格式变更**（用户约定，自 `b5fa2b3`）：不加 `feat:`/`fix:` 前缀，中文动词开头，参考历史提交风格；审核方式为对话内交互式 diff，不生成预览文件。

## 9. 失败尝试与禁区（很重要）

### 9.1 已发生过的失败/踩坑及处理
1. **Docker Desktop 未运行 / 容器退出**
   - 现象：`docker info` 报 Docker daemon 不可用（涉及 `npipe ... DockerDesktopLinuxEngine` 缺失；原始报错全文【不确定】）；`my-mysql`、`my-emqx` 曾处于 `Exited (255)`。
   - 处理：通过 `powershell.exe -NoProfile -Command "Start-Process 'C:\Users\29307\AppData\Local\Programs\DockerDesktop\Docker Desktop.exe'"` 启动 Docker Desktop（安装路径不在 `Program Files`），等待可用后 `docker compose up -d`。
   - 不要重复：不要先假定 Docker 已启动；不要停止/删除其他无关容器。
2. **Mockito 链式 `thenThrow` 后再次 `when` 引发真实异常**
   - 位置：`IngestDeviceRegistryTest.refreshReflectsChangesAndRetainsSnapshotWhenRefreshFails`。
   - 失败原文：`RuntimeException: db down`。
   - 原因：对已配置 `.thenThrow(...)` 的 mock 再调用 `when(deviceMapper.selectList(any())).thenReturn(...)` 会触发 mock 并再次抛出异常。
   - 处理：拆出 `refreshReflectsDeletedPoint` 测试，失败场景末尾改为 `verify(deviceMapper, times(3)).selectList(any())`；后续测试通过。不要重复这种 Mockito 写法。
3. **MSYS `kill` 无法停止 Windows Java 进程**
   - 现象：`kill $(cat pid)` 后 Java 进程仍存活。
   - 处理：从日志读取真实 Windows PID，使用 `taskkill //F //PID <pid>`（本次临时平台 PID 27596、驱动 PID 31412 已停止）。
4. **Windows 控制台中文乱码**
   - 现象：Maven/Java 控制台捕获输出中文显示乱码。
   - 处理：临时运行加 `-Dfile.encoding=UTF-8 --logging.charset.console=UTF-8` 并重定向日志文件；这是控制台编码问题，不是代码缺陷。
5. **Python 缺少 Paho MQTT 模块**
   - 现象：`python` 可用但无 `paho.mqtt.client`。
   - 处理：使用单文件 Java Paho 发布器 `/tmp/MqttPublish.java` + `/g/maven-repo/.../org.eclipse.paho.client.mqttv3-1.2.5.jar` 注入测试报文；该 helper 已删除。
6. **Git Bash `curl` 直接发送中文 JSON 导致 400**
   - 请求：`PUT /api/devices/sim-01`，body 含 `"deviceName":"Modbus 模拟器设备"` 等中文。
   - 错误原文：`{"timestamp":"2026-12-16T06:54:30.988708Z","status":400,"error":"Bad Request","message":"请求体格式错误","path":"/api/devices/sim-01"}`。
   - 原因：Git Bash → Windows `curl` 命令行编码导致请求体不是合法 UTF-8 JSON（非服务端校验逻辑错误）。
   - 影响：该次禁用失败后仍发布的值 `555` 因设备实际仍启用而入库；后续已按合成测试数据清理。
   - 处理：改用 Python `urllib` 先 GET 当前 JSON，再以 `ensure_ascii=False` 的 UTF-8 编码 PUT，成功保留中文；或使用 UTF-8 文件作为 `--data-binary @file`。不要在 Git Bash 命令行直接传中文 `-d` JSON。
7. **死信目录不存在导致的 `ls` 非零退出**
   - 现象：`ls /c/Users/29307/Desktop/iot-project/iot-platform/data/dead-letter` 返回 `No such file or directory`（exit 2）。
   - 事实：这是预期结果，因为当前阶段被拒绝数据不写死信且未制造持久化失败；不是死信路径配置错误。
8. **数据库查询列名错误（命令侧失误）**
   - 错误原文：`ERROR 1054 (42S22) at line 1: Unknown column 'quantity' in 'field list'`。
   - 正确列名：`collection_task.register_count`（不是 `quantity`）。不要重复。
9. **摘要测试数量不一致**
   - 摘要写“32 个 targeted tests passed”；实际 Surefire 报告 6 个 targeted 测试类合计 **33** 个测试（1+7+6+4+7+8=33）。应以 33 为准。
10. **临时测试数据污染**
    - 涉及 `verify-temp`、合成值 `555/557/558/559` 等；已在结束前删除，保留原始 `sim-01/value` 种子配置与历史旧数据。后续再做 E2E 必须记录并在结束时清理。
11. **全量测试启动真实上下文时的外部依赖与 8080 端口 401（历史，已在 Testcontainers 阶段解决）**
    - 事实（2026-12-16 15:32 全量 `mvn -B test` 日志）：`IotPlatformApplicationTests` 会连接本地 MySQL 与 EMQX（订阅 `device/+/data`）；`ModbusDriverApplicationTests` 会连接 MQTT（订阅 `device/+/cmd`）并按默认 `config-url=http://localhost:8080/api/collector/config` 拉取配置。
    - 现象：8080 上运行的是无关项目 `TomShopApplication`，对配置请求返回 `401 Unauthorized`（`{"code":401,"message":"请先登录后再操作",...}`），驱动记录 `WARN 拉取采集配置失败，保留上一版配置: ...HttpClientErrorException$Unauthorized: 401...`；测试仍通过，未调度任务、未写库、未产生死信。
    - 不要误判：该 401 不是 `iot-platform` 返回，也不是本项目代码缺陷；全量测试前需确认本地 MySQL/EMQX 可用，且知道 8080 可能是其他项目。
    - 现状（`a003481` 之后）：已改为 Testcontainers + 测试配置 + 配置桩，不再连接本地 MySQL/EMQX、不访问 8080；保留此条仅作历史说明。
    - 另：`modbus-driver` 的 Maven 构建会输出 `[ERROR] 'dependencies.dependency.systemPath' for javax.comm:comm:jar must specify an absolute path but is ${project.basedir}/lib/comm.jar` 模型警告，属 jlibmodbus 传递依赖问题，不影响 `BUILD SUCCESS`，不要当作测试失败。
12. **Testcontainers 1.19.8 与 Docker 29 不兼容**
    - 现象：Testcontainers 1.19.8（Spring Boot 3.3.5 默认管理版本）报 `Could not find a valid Docker environment`，内部 `NpipeSocketClientProviderStrategy: failed with exception BadRequestException (Status 400: ...)`；Docker Server 29.8.0 的 APIVersion 为 1.56、MinAPIVersion 为 1.40。
    - 处理：两个 `pom.xml` 增加 `<testcontainers.version>1.21.4</testcontainers.version>`；首次运行时下载 1.21.4 依赖（aliyunmaven）并拉取 `testcontainers/ryuk:0.12.0`、`emqx/emqx:6.3.3`。之后测试正常。
    - 不要重复：不要回退为 Boot 默认的 1.19.8，也不要通过降级 Docker 解决。
13. **`withInitScript` 多次调用只执行最后一个脚本**
    - 现象：同时 `withInitScript("db/schema.sql")` 与 `withInitScript("db/02_device_task.sql")` 时只执行最后一个，报错 `Script execution failed (db/02_device_task.sql:8): EXECUTE stmt`，根因 `Table 'iot_platform.device_data' doesn't exist`。
    - 处理：改用 `MountableFile.forClasspathResource("db/schema.sql")` → `/docker-entrypoint-initdb.d/01_schema.sql`、`db/02_device_task.sql` → `/docker-entrypoint-initdb.d/02_device_task.sql`。
    - 不要重复：不要再对 `MySQLContainer` 连续多次调用 `withInitScript`。
14. **Ryuk 清理延迟数秒（不是容器泄漏）**
    - 现象：Maven 退出后数秒内 `docker ps -a` 仍能看到随机命名的 `emqx/emqx:6.3.3` 容器和 `testcontainers-ryuk-*` 容器。
    - 处理：等待约 10 秒后再次查看即消失，只剩项目容器；这是 Ryuk 的回收延迟。
    - 不要重复：不要误判为泄漏并手工删除，也不要因此去停/删其他容器。
15. **Docker Desktop 未运行时的表现（2026-12-17 曾出现，CI 验证前已恢复）**
    - 当时核对：`docker ps` 报 `failed to connect to the docker API at npipe:////./pipe/dockerDesktopLinuxEngine ... The system cannot find the file specified`；`3307/1883/8080/8081` 均无监听。
    - 影响：此时运行 `mvn test`、`docker exec my-mysql ...` 等都会失败；需要用户先启动 Docker Desktop（并按需 `docker compose up -d` 启动本地项目容器）。
    - 不要重复：不要在未确认 Docker 可用时反复重跑测试并误判为代码问题；也不要擅自修改 Docker 配置。CI 阶段验证时 Docker Desktop 已恢复运行。
16. **GitHub Actions 无法在本地真实执行；PyYAML 未安装**
    - 现象：本机 `python -c "import yaml"` 报 `ModuleNotFoundError: No module named 'yaml'`；也没有 `actionlint`/`yq`/`ruby`。
    - 处理：用 `C:/Users/29307/.m2/repository/org/yaml/snakeyaml/2.2/snakeyaml-2.2.jar` + `java` 单文件程序解析 `.github/workflows/ci.yml`，输出 `YAML_OK`、jobs/matrix/steps 正确；本地再按 CI 同命令跑两模块 `mvn -B -ntp test` 通过。
    - 局限：本地只能验证 YAML 语法与测试命令，不能验证 Actions runner 环境、`actions/checkout@v4`/`actions/setup-java@v4`/`actions/upload-artifact@v4` 实际执行与 Testcontainers 在 GitHub runner 上的行为；这些需推送后在 GitHub Actions 页面观察首轮运行。
    - 注意：SnakeYAML 按 YAML 1.1 解析时把顶层 `on` 显示为布尔 key `true`，这是解析器差异，GitHub Actions 使用 YAML 1.2 能正确识别 `on:`，不是 YAML 写错。
17. **JVM UTC 时区导致 CI 设备状态测试失败（run `50245671157`）**
    - 现象：head `2c3c04b` 的 GitHub Actions 失败（本地 `zh_CN`/Asia/Shanghai 环境曾通过）；根因是 `Timestamp.valueOf(LocalDateTime)` 依赖 JVM 默认时区，而测试/CI runner 的 JVM 可能为 UTC，数据库会话为 `Asia/Shanghai`，条件 SQL 的时间比较错位。
    - 处理：`54cf1af` 在 `DeviceStatusServiceImpl.toTimestamp` 改为 `Timestamp.from(value.atZone(ZoneId.of("Asia/Shanghai")).toInstant())`；`DeviceCommandServiceImpl` 同样显式 `ZONE` 转换；新增 UTC 专项验证命令 `mvn -B -ntp -Dtest=DeviceCommandIntegrationTest -DargLine="-Duser.timezone=UTC" test`（6/6 通过）；后续 CI run `50259574756`、`50611480374` 均通过。
    - 不要重复：任何写库/查询的时间参数不要用 `Timestamp.valueOf(LocalDateTime)` 或依赖系统默认时区；本地测试通过后仍需考虑 CI 时区，新增时间相关测试建议做 UTC 专项验证。
18. **驱动 `MqttGatewayIntegrationTest` 收到其他发布者 ACK 的竞态（`8dcee35` 开发中已修复）**
    - 现象：Spring 测试上下文共享 MQTT 订阅，测试中采集器发布的 ACK 可能被其他测试/平台侧发布的消息干扰，直接取队列首条可能不是本测试的 ACK。
    - 处理：按 `commandId` 与测试专属 `collectorId` 过滤 ACK，并设置 5s 超时轮询；测试中 `command-handler` 线程名断言与 ACK 字段断言均通过。
    - 不要重复：MQTT 集成测试消费共享主题时必须按唯一 commandId/collectorId 等关联字段过滤，不要假设队列首条即目标消息。
19. **旧本地库缺少新表/新列；`my-mysql` 当前停止**
    - 事实：本地库最后一次核对仅基于最早的 `schema.sql` 与 `02_device_task.sql`；`03_security.sql`、`04_device_status.sql`、`05_command.sql` 对应的安全表、设备状态列/`collector_status`、`device_command` 表尚未确认已应用到本地库；2026-12-21 核对时 `my-mysql`、`my-emqx` 已退出，3306 端口被非本项目 MySQL 监听。
    - 不要重复：不要假设本地旧库启动后即可运行最新代码；不要未确认就 `docker compose down -v` 或删除 `mysql-data` 卷；需要本地 E2E 时先经用户确认启动 `my-mysql`/`my-emqx`/`my-redis` 并执行缺失 SQL 脚本（04/05 幂等）。
20. **本机 6379 Redis 被本地服务占用**
    - 事实：本机 `redis-server` 监听 `127.0.0.1:6379`（PID 会变化，2026-12-21 核对时为 7004）；Compose 的 `my-redis` 映射 `6380:6379`；平台示例配置默认 `REDIS_PORT:6380`；Testcontainers 集成测试使用独立 `redis:7` 随机端口容器。
    - 不要重复：不要停止/重启本机 6379 Redis；不要把 Compose Redis 改成 6379 或假设 6379 属于本项目；本地 E2E 时使用 6380 或临时端口覆盖。
21. **纯 Markdown 提交不触发 CI；历史失败不代表当前失败**
    - 事实：`f6baf1d` 后 `paths-ignore: ['**.md']`，只改 `MIGRATION_HANDOFF_v1.md` / `README.md` 的提交不会产生新 Actions run；最新绿跑是代码提交 `8dcee35` 的 run `50611480374`。
    - 不要重复：不要等待或声称文档提交有新的 CI 运行；引用 CI 结果时注明对应 head SHA 与 run ID，不要把 `50245671157`（已修复）当成当前缺陷。
22. **控制指令 ACK 状态机细节（实现与测试依据）**
    - 事实：`SENT` 下的 `SUCCESS` 与 `TIMEOUT` 下的迟到 `SUCCESS` 不校验 `attempt`；`FAILED`（无论 SENT 还是 TIMEOUT）才要求 `event.attempt == currentAttempt`；`SENT` 下可重试失败只记录错误并保持 `SENT`，不直接增加 attempt，attempt 递增由扫描 `RETRY_CLAIM_SQL` 在 `next_retry_at` 到期后执行。
    - 不要重复：修改状态机时不要误将 SUCCESS 强制要求 attempt 匹配，也不要在 ACK 消费线程里直接递增 attempt；需同步更新 `DeviceCommandIntegrationTest` 与 `CommandHandlerTest`。
23. **EMQX 容器启动竞态导致驱动上下文启动失败（CI run `50731418062`，`5d59e68`）**
    - 现象：`Wait.forListeningPorts(1883)` 已判定容器就绪，但驱动连接仍报 `MqttException: Connection lost`（`Caused by: java.io.EOFException`），`ModbusDriverApplicationTests`/`MqttGatewayIntegrationTest` 上下文启动失败；本地曾通过、CI 偶发。
    - 根因：端口已监听 ≠ MQTT 协议栈就绪，EMQX 启动存在窗口。
    - 处理：`3812d4c` 给 `MqttGateway` 首次连接加指数退避重试（默认 5 次、500ms→5s，每次重建客户端与线程池），后续 CI 全绿。
    - 不要重复：不要把此类失败当代码逻辑缺陷回滚功能；不要靠固定 sleep 等待容器，用应用层重试容忍竞态。
24. **UTC 时区 + 先查后改竞态导致状态历史重复/漏记（CI run `50994532424`，`b622f25`）**
    - 现象：`DeviceStatusHistoryIntegrationTest` 报 `Expected size: 1 but was: 3`（历史重复）与 `expected: 3L but was: 2L`（分页计数）；本地上海时区通过、CI UTC 失败。
    - 根因：测试时间参数依赖 JVM 默认时区错位 + 状态翻转“先查后改”存在并发窗口，扫描与心跳互相覆盖。
    - 处理：`bc0093c` 目标查询 `ORDER BY device_id FOR UPDATE` 行锁、逐行条件 UPDATE 仅 `updated>0` 写历史、事务回滚；测试统一 `Asia/Shanghai` 并避开扫描窗口；UTC 复跑 2/2。
    - 不要重复：状态翻转类逻辑不要先查后改；时间相关测试必须显式时区并做 UTC 专项。
25. **`@ConditionalOnProperty` 连带移除线程池 Bean 导致启动失败（`c8bf315` 开发中修复）**
    - 现象：`iot.websocket.enabled=false` 时应用启动失败，无条件的 `DashboardPushService` 找不到 `dashboardPushExecutor` Bean。
    - 根因：开关条件加在整个 `WebSocketConfig` 上，把线程池 Bean 一起撤掉。
    - 处理：线程池始终注册，仅在 `registerWebSocketHandlers` 内判开关；`WebSocketConfigTest` 锁定该行为。
    - 不要重复：功能开关不要误伤被其他无条件 Bean 依赖的基础设施 Bean。
26. **`SessionLimitExceededException` 逃逸原 catch（`c8bf315` 加固轮新测试揪出）**
    - 事实：Spring 6.1 的 `SessionLimitExceededException` 继承 `RuntimeException` 而非 `IllegalStateException`，`catch (IOException | IllegalStateException)` 接不住，背压超限异常会漏到推送线程。
    - 处理：`DashboardSession.send` 显式捕获该异常并走 `close(SESSION_NOT_RELIABLE)` 清理。
    - 不要重复：不要凭异常名推断继承关系，用 `javap` 核实（本地仓库在 `G:/maven-repo`）。
27. **原生 `ServletServerContainerFactoryBean` 在 MockMvc 模拟容器下炸上下文（`c8bf315` 加固轮）**
    - 现象：新增容器参数 Bean 后首轮全量回归 41 个共享上下文测试错误；`afterPropertiesSet` 强校验 ServletContext 必须有 `ServerContainer` 属性，MockMvc 模拟容器没有。
    - 处理：`LenientServerContainerFactoryBean` 守卫子类，仅真实容器就绪时应用参数；真实 Tomcat 集成断言验证生效。
    - 不要重复：不要直接在共享上下文注册强校验的容器工厂而不考虑 MockMvc 测试。
28. **Spring 6.1 事务同步测试写法（`DashboardEventListenerTest`）**
    - 事实：`@TransactionalEventListener(AFTER_COMMIT)` 由 `TransactionSynchronization.afterCompletion(STATUS_COMMITTED)` 驱动，不是 `afterCommit()`；模拟提交要调 `afterCompletion(TransactionSynchronization.STATUS_COMMITTED)`。
    - 不要重复：不要用 `afterCommit()` 模拟 AFTER_COMMIT 监听器触发，会误判“回滚也推/提交不推”。
29. **SSH 443 推送被代理连续断开（2026-12-23）**
    - 现象：`git push ssh://git@ssh.github.com:443/...` 连续两次 `Connection closed by 198.18.0.82 port 443`（此前经验是重试即成，本轮重试无效）。
    - 处理：清代理环境变量走 HTTPS + credential manager 一次成功；fetch 同样清代理。
    - 不要重复：不要在 SSH 通道死磕多次；两条通道都失败时先检查代理/凭据，不要误判仓库权限。
30. **测试构造参数与常量名写反（开发期小坑）**
    - 事实：`DevicePointCreateRequest` 末两参为 `writable, enabled`，写反会导致数据被 `DEVICE_DISABLED`/`POINT_DISABLED` 拒收，集成测试假失败；`AuthAttributes` 用户名常量是 `USERNAME` 不是 `USER_NAME_KEY`；record DTO 用访问器（`xxx()`）不是 getter。
    - 不要重复：构造测试数据前核对 DTO 字段顺序与常量名；`ServerContainer.setDefaultMaxTextMessageBufferSize(int)` 与工厂 `setMaxTextMessageBufferSize(Integer)` 签名不同，断言/调用注意类型。

### 9.2 禁区/不要重复的动作
- 未经预览和用户明确确认，不修改文件、不提交、不推送；用户已明确批准的阶段提交（`02fc348`、`d282b79`、`726ea02`、`a003481`、`09a2153`、`fe3f0f3`、`f54bacd`、`f6baf1d`、`bc95e51`、`27dafad`、`2c3c04b`、`54cf1af`、`8dcee35`、`5d59e68`、`3812d4c`、`9500902`、`cd7349c`、`b622f25`、`bc0093c`、`b5fa2b3`、`c8bf315`）及本次交接文档更新（用户原话“按照之前的风格和习惯，更新迁移交接文档并且提交推送到GitHub仓库”）已完成/已授权；后续新改动（含再改交接文档内容）仍遵循先预览再确认。
- **提交信息不加 `feat:`/`fix:` 等 Conventional 前缀**（用户约定，自 `b5fa2b3` 起），中文动词开头；审核用对话内交互式 diff，不生成 REVIEW_PREVIEW.md 等预览文件。
- 不提交/不暂存：`.env`、`iot-platform/.../application.yaml`、`modbus-driver/.../application.yaml`、`data/dead-letter/`、`iot-code.jpg`；不覆盖已有本地 `application.yaml`；不把 `.example.yaml` 改成自动加载名；不把 `application-test.yaml` 误当作本地配置。
- 不删除 MySQL 数据卷/命名卷、不执行 `docker compose down -v`、不清空 `device_data` 历史数据、不删除 `sys_*`/`collector_status`/`device_command` 数据；数据库测试数据清理前需确认范围并记录。
- 不操作无关 Docker 容器（dify `docker-*`、`ruoyi-mysql`、`cache-demo-redis` 等）；不停止本机 6379 `redis-server`；不手工删除 Ryuk 管理的随机测试容器（等待约 10 秒自动清理）。
- 不在 Docker Desktop 未运行时反复重跑测试或误判为代码失败；本地 E2E 启动/停止项目容器前需与用户确认，停止 Windows Java 进程必须用真实 PID `taskkill //F //PID`，不用 MSYS `kill`。
- 不把 Testcontainers 测试说成“完整业务集成测试”：当前集成测试已覆盖安全/RBAC/审计、设备在线状态与翻转历史、控制指令生命周期与管理面、入库幂等去重、死信重放治理、实时看板 WebSocket 与驱动 MQTT 命令 ACK；仍缺少入库连接故障回队/指数退避/批量降级的业务集成测试，不能宣称这些已集成验证。
- 不把 `REGISTRY_UNAVAILABLE` 说成已经过 E2E 或集成测试实测（目前仅 `IngestDeviceRegistryTest` 单元测试证据）；不把历史 E2E 结论套用到新增安全/状态/指令阶段。
- 不在未加载/未执行最新 SQL 脚本的本地库上声称新功能 E2E 通过；不假设本地库已有 `sys_*`、`collector_status`、`device_command`。
- 不把 UTC 时区问题当作已翻篇：新增时间相关 SQL 必须显式 `Asia/Shanghai`；提交前建议做 `-Duser.timezone=UTC` 专项测试。
- 不把 `SENT` 下 `SUCCESS` ACK 改成强校验 attempt（当前实现与测试约定见 9.1 第 22 条）；不在未同步测试的情况下改 ACK 状态机。
- 不引用已过时结论：当前测试数 **208**（平台 168、驱动 40），不是 94/48/46；当前 SQL 脚本 **9** 个、权限 **32** 项，不是 5 个/29 项；当前 Java 21，不是 17；当前 CI `paths-ignore '**.md'` 且 actions checkout/setup-java 为 v5；最新绿跑是 `c8bf315` 的 run `51257098561`，不是 `50611480374`。
- 不让死信终态复活：入库 UPSERT 不改写 `status`/`replay_count`；重放失败不产生新死信行；不在重放链路调 `deadLetterStore.write`；不把重放塞进入库内存队列。
- 不在看板模块做前端、不新增权限种子、不让推送回压业务线程；不在 `AFTER_COMMIT` 监听器里做网络 IO；不把 WS 开关条件加到线程池 Bean 上。
- 不宣称看板消息可靠必达：单实例进程内广播、断线不补发、队列满/慢客户端会丢弃或断开，数据完整性以 `device_data` 为准。
- 不宣称文档提交产生新 CI run；引用 Actions 状态必须带 run ID/head SHA；不把 `50245671157` 历史失败当当前缺陷。
- 不把 `target/` 下旧 jar 当作最新代码产物；要本地运行新功能需重新打包并确认 SQL 已应用。
- 不把中文 JSON 直接塞 Git Bash `curl -d`；不用 Python paho 直接假设环境可用；不让被拒绝数据进入死信；不把质量拒绝和持久化失败混为一谈。
- 不要把历史 `humidity`、`sim-02/temperature`、`sim-01/value` 历史行误认为 E2E 残留或随意删除。
- 不重新运行临时 E2E 后忘记停止临时进程/容器或遗留测试点位/测试数据；不擅自清空 `device_data`。
- 不将控制指令语义误述为“202 即设备执行成功”；业务结果必须看 ACK/查询状态或 `TIMEOUT/FAILED`。
- 不在未经核对的情况下声称 GitHub Actions 已跑绿：以 `gh run list`/Actions 页面实际结果为准。

## 10. 待办事项（按优先级）

### P0：已完成 / 新会话先确认
1. **已完成：历史阶段（入库质量、Testcontainers、CI）**
   - `02fc348` 入库质量检查、`d282b79` 交接文档、`a003481` Testcontainers、`fe3f0f3` GitHub Actions CI、`bc95e51` Java 21、`f6baf1d` CI 忽略 Markdown；均已推送并同步。
2. **已完成：安全模块（`27dafad`）**
   - Redis 不透明 Token、RBAC（29 权限，内置 admin/operator）、`AuthFilter`/`@RequirePerm`、用户/角色/权限/审计接口、操作审计异步落库；`sql/03_security.sql`；CI run `50224231357` success。
3. **已完成：设备在线状态（`2c3c04b` + 时区修复 `54cf1af`）**
   - 驱动心跳/retained 在线状态/LWT/优雅关闭；平台心跳合并、条件 SQL、采集器状态时间序、离线原因、禁用/重启用边界；`sql/04_device_status.sql`；CI run `50259574756` success。
4. **已完成：控制指令生命周期（`8dcee35`）**
   - 202 下发 + `device_command` 持久化、超时重试、ACK 状态机/迟到 ACK、状态查询；驱动 `CommandHandler` 单线程处理与去重缓存；`sql/05_command.sql`；CI run `50611480374` success。
5. **已完成：契约冻结与 API 标准化（`5d59e68`）**
   - 统一响应 `ApiResponse`、全列表分页 `PageResult`、OpenAPI 3/Swagger UI、`command:query` 权限拆分；`sql/06_contract.sql`；CI 失败（EMQX 竞态）由 `3812d4c` 修复。
6. **已完成：数据面收敛（`3812d4c`/`9500902`/`cd7349c`）**
   - value 非空/有限数校验、MQTT 首次连接重试、eventTime 幂等去重（`sql/07_dedup_event_time.sql`）、DeadLetterStore 接口抽象；CI run `50830060947`/`50975859650`/`50985641700` success。
7. **已完成：控制面收敛与原子化修复（`b622f25` + `bc0093c`）**
   - 状态翻转历史（`sql/08_device_status_history.sql`）、指令列表/取消/重试、离线策略、队列监控；行锁原子化修复 CI 失败；run `51019717256` success。
8. **已完成：死信重放与 MySQL 化（`b5fa2b3`）**
   - `sql/09_dead_letter.sql`、死信管理接口、防循环四层、JSONL 降级；权限 32 项；run `51054363616` success；提交信息格式自本提交起去前缀。
9. **已完成：实时看板 WebSocket 后端（`c8bf315`，仅后端无前端）**
   - `/ws/dashboard` 三类消息、订阅过滤、双鉴权、背压、容器超时/停机清理/Origin 收紧；run `51257098561` success。
10. **已完成：测试与文档**
   - 2026-12-23 全量 **208/208** 通过（平台 168、驱动 40）；README 已同步最新能力/接口/配置/限制/路线图；本次交接文档更新已获用户授权提交推送。
11. **待确认（非代码缺陷）：本地旧库与手工 E2E**
   - 本地 `my-mysql`/`my-emqx` 当前停止，旧库未验证已执行 `03`–`09` 脚本（尤其 `07` 的 NOT NULL 回填与唯一键）；最新阶段未在本地 Compose 全链路做手工 E2E（仅 Testcontainers 集成测试覆盖）。如需手工验证，需用户确认启动容器与执行脚本。

### P1：下一阶段功能（等待用户选择，不得自行开工）
- 候选项（来自 README 路线图未勾选部分与看板审查清单范围外项，按推荐顺序供用户选择）：
  1. **看板前端（ECharts）与阈值告警**：后端推送已就绪（`c8bf315`），前端展示与告警规则待做；
  2. **看板增强**：概览统计定时广播（在线数/死信 PENDING/队列积压，无会话不聚合）、REST 首屏快照接口（`/api/dashboard/overview` 类）、高频数据最新值合并/优先级节流（100~500ms）；
  3. **完整业务集成测试补齐**：入库连接故障回队/指数退避、批量降级与死信写入恢复等仍缺；
  4. **JWT 无状态鉴权**：当前 Redis Token 可即时吊销，是否替换/兼容由用户决定；
  5. **其他**：平台多实例消息总线汇聚、多驱动实例横向扩展（较后）、审计/死信/指令归档清理、降级 JSONL 死信自动导回工具等。
- 用户尚未确认下一项；不得自行开工。

### P2：质量与工程化
- 保持 CI 绿：push/PR 到 `main`（代码/配置变更）自动运行两模块矩阵；`paths-ignore: '**.md'` 下文档提交不触发，新增代码提交后核对 Actions 结果。
- 在 Testcontainers 基础上补足未覆盖业务集成测试（入库连接故障回队/批量降级等）；当前集成测试覆盖范围为安全、设备状态与历史、控制指令与管理面、幂等去重、死信重放、实时看板 WebSocket、驱动 MQTT。
- 本地旧库升级与全链路验证：启动 `my-mysql`/`my-emqx`/`my-redis` 前先确认；按顺序执行 9 个 SQL；必要时重新打包 jar 并记录测试数据清理。
- 保持 README 与最新行为/接口/配置/限制/路线图同步；新增模块及时补示例配置与测试配置。
- 检查并处理历史数据是否保留（先问用户，不能擅自删）；审计日志归档/清理策略待用户确定。
- 交接文档已纳入 Git 管理；维护节奏（每阶段更新 vs 多轮后集中生成）待用户决定。

## 11. 开放问题/需要用户确认

1. **下一阶段做哪一项？** 平台治理（契约/数据面/控制面/死信）与实时看板后端已完成；候选项见 P1（看板前端 ECharts+阈值告警、概览统计/首屏快照/合并节流、补齐业务集成测试、JWT 等），需用户选择并预览方案后再开工。
2. **是否在当前令牌体系上引入 JWT？** 当前是 Redis 不透明 Token（可即时吊销），OpenAPI 文档已落地（`5d59e68`）；JWT 是否替换/兼容由用户决定。
3. **30 秒配置刷新控制空窗**：此前用户提出“等封装 websocket 的时候来做”；`c8bf315` 看板后端未包含该项处理，是否随看板前端/告警阶段一并处理需用户确认。
4. **审计日志归档清理**：用户曾询问“审计日志审核的边界在哪里，什么阶段来加归档清理”；当前只做到异步写入/分页查询与截断，归档清理策略与触发条件待定（死信表/指令表同样暂无归档清理）。
5. **本地运行与手工 E2E**：`my-mysql`、`my-emqx` 已停止、本地库未验证 `03`–`09` 新脚本（尤其 `07` 的 NOT NULL 回填）；新会话是否启动完整链路做手工 E2E（含重新打包、死信重放/看板 WS 接口验证），需要用户确认。
6. **历史数据保留策略**：本地旧库仍保留历史 `sim-01/humidity`、`sim-02/temperature` 与 `sim-01/value` 行（最近核对为 2026-12-16，当前容器停止）；是否清理成演示基线需用户决定。
7. **全量测试/CI 是否作为提交前硬性要求**：目前各阶段均全量跑通并等 CI 绿，但尚未形成固定规则；Testcontainers 需要 Docker Desktop 运行。
8. **交接文档维护节奏**：当前实际做法是用户明确要求“更新迁移交接文档并提交推送”（本次原话“按照之前的风格和习惯，更新迁移交接文档并且提交推送到GitHub仓库”）；是否改为每阶段固定更新仍可由用户决定。
9. **无关 Docker 容器**：dify `docker-*` 16 个运行中及 `ruoyi-mysql`/`cache-demo-redis` 等属于其他项目；不要触碰。

## 12. 不确定或可能因压缩丢失的信息

### 12.1 摘要与实际代码逐项核对（2026-12-23 文档更新时，只读命令核对）
| 摘要/条目 | 实际代码/仓库核对结果 | 结论 |
|---|---|---|
| 最新提交 `c8bf315` 实时看板 WebSocket，31 files +2743/-4 | `git log`/`git show --stat` 一致；提交时间 2026-12-23 13:31:37 +0800 | 一致 |
| 前序 7 个代码提交 `b5fa2b3`/`bc0093c`/`b622f25`/`cd7349c`/`9500902`/`3812d4c`/`5d59e68` 的统计与时间 | `git show --stat --format` 逐个核对一致（见 4.12–4.19） | 一致 |
| 工作区/同步状态 | 修改前 `git status -sb` 为 `## main...origin/main`、`git rev-list --left-right --count origin/main...HEAD` 为 `0 0`；仅 `MIGRATION_HANDOFF_v1.md` 将被本次文档更新修改 | 一致（推送后需复核） |
| 全量 208/208（platform 168、driver 40） | 逐类计数来自 `target/surefire-reports/*.txt`（28+9 类），与 CI run `51257098561` 日志 `Tests run: 168/40, Failures: 0` 一致；详见 6.2.1 | 已执行验证 |
| SQL 共 9 个并被容器初始化挂载 | `git ls-files sql` 列出 9 个；`AbstractIntegrationTest` 9 处 `withCopyFileToContainer` 挂载 `01..09`；`04`–`09` 幂等 | 一致 |
| 契约冻结类与统一响应 | `GlobalResponseAdvice`（排除 collector config/文档/String/ApiError）、`ApiResponse`、`PageRequest`（1/20/100）、`PageResult`、`OpenApiConfig`、springdoc 2.6.0 存在并核对 | 一致 |
| 权限 32 项与 command:query 拆分 | `sql/06_contract.sql` 增 `command:query` 并给 operator 补授；`sql/09_dead_letter.sql` 增 `deadletter:view/replay`；29+1+2=32 | 一致 |
| 数据面校验与幂等 | `IngestRejectionReason` 10 项（含 VALUE_MISSING/VALUE_NOT_FINITE）；`IngestMessageValidator` value 校验在 registry 检查前、eventTime 缺失/非法回退接收时间；`DeviceDataMapper` `ON DUPLICATE KEY UPDATE id=id`；`sql/07` id 派生回填 | 一致 |
| 死信治理 | `MysqlDeadLetterStore` @Primary + JSONL 降级；`DeadLetterController` 5 端点权限核对；`DeadLetterProperties` 5/50/200；`sql/09` 唯一键与 status/replay_count 注释核对 | 一致 |
| 控制面与状态历史 | `DeviceController` 状态历史端点、`CommandController` 列表/取消/retry 权限（command:query/control:execute）、`OfflinePolicy`、`CommandProperties.offlinePolicy=LENIENT`、`sql/08` 表结构核对 | 一致 |
| WebSocket 模块 | `ws/` 9 类 + `WebSocketConfig`（Lenient 工厂/线程池无条件注册）+ `WebSocketProperties` 默认值 + `AuthFilter` WS GET 白名单 + 3 个领域事件 + 三处业务钩子核对 | 一致 |
| 驱动 MQTT 重试与 eventTime | `MqttProperties.connectRetryBaseDelayMs=500/MaxDelayMs=5000`；示例 yaml `connect-retry-*`；`CollectorTaskExecutor` eventTime 上报 | 一致 |
| CI workflow 当前版本 | `ci.yml` paths-ignore `'**.md'`、checkout@v5/setup-java@v5、Temurin `'21'`、矩阵两模块、`mvn -B -ntp test`、失败上传 surefire | 一致 |
| GitHub Actions 运行记录 | `gh run list` 核对：`51257098561` success（c8bf315）、`51054363616` success（b5fa2b3）、`51019717256` success（bc0093c）、`50994532424` failure（b622f25）、`50985641700` success（cd7349c）、`50975859650` success（9500902）、`50830060947` success（3812d4c）、`50731418062` failure（5d59e68）；两次失败根因经 `--log-failed` 提取确认 | 一致 |
| 当前 Docker/端口环境 | 2026-12-23 核对：`my-modbus-sim` Up 42 minutes；`my-mysql`/`my-emqx` Exited(0) 4 days；dify 16 容器运行；3306（PID 9372）/6379（PID 7256）监听，1502 等未见监听 | 一致（快照会变化） |
| 本地数据库与最新 E2E | 2026-12-23 未查询本地库（`my-mysql` 停止）；平台治理/看板阶段未做本地手工 E2E，仅有 Testcontainers 集成测试证据 | 未验证项已标注 |
| 本次文档提交 | 仅修改 `MIGRATION_HANDOFF_v1.md`；提交/推送在更新完成后执行，SHA 以 `git log -1` 为准 | 待执行后核对 |

核对结论：**平台治理 7 个提交与实时看板 `c8bf315` 的源码结构、SQL 脚本（9 个）、权限（32 项）、测试类/数量（208）、示例与测试配置、CI 运行结果（含两次失败根因）均与交接摘要一致。历史阶段事实已在 4.2–4.11、6.2.2–6.2.5、7.3、12.2 保留。明确未验证项：本地旧库脚本应用（03–09）与最新阶段本地手工 E2E；不得将集成测试结果表述为本地 Compose 全链路 E2E。**

### 12.2 历史核对：摘要与实际代码逐项核对（2026-12-21，只读命令核对，当时 HEAD `8dcee35`）
| 摘要/条目 | 实际代码/仓库核对结果 | 结论 |
|---|---|---|
| 最新提交 `8dcee35` 控制指令生命周期，33 files +2451/-148 | `git log`/`git show --stat` 一致；提交时间 2026-12-20 18:08:21 +0800 | 一致 |
| 前序提交 `54cf1af`（1 file）、`2c3c04b`（38 files）、`27dafad`（68 files）、`bc95e51`（4 files）、`f6baf1d`（1 file） | `git log` 与 `git show --stat` 记录一致 | 一致 |
| 工作区/同步状态 | 修改前 `git status -sb` 为 `## main...origin/main`、`git rev-list --left-right --count origin/main...HEAD` 为 `0 0`；仅 `MIGRATION_HANDOFF_v1.md` 将被本次文档更新修改 | 一致（推送后需复核） |
| 全量 94/94（platform 60、driver 34），UTC 专项 6/6 | 测试类与数量来自 `target/surefire-reports` 与全量运行结果；UTC 命令 `-Dtest=DeviceCommandIntegrationTest -DargLine="-Duser.timezone=UTC"` 6/6；详见 6.2.2（历史） | 已执行验证 |
| SQL 共 5 个并被容器初始化挂载 | `git ls-files sql` 列出 5 个；`AbstractIntegrationTest` 挂载 `db/schema.sql`→`01` 至 `db/05_command.sql`→`05`；`04`/`05` 为幂等脚本 | 一致 |
| 安全模块类与权限 | `git ls-files` 存在 `annotation/`、`audit/`、`security/`、相关 controller/service/entity/mapper；`sql/03_security.sql` 含 29 权限、admin/operator 种子；`AuthFilter` 白名单与 401/503、`PermissionInterceptor` 403、`OperateLogAspect`/`AuditLogAsyncWriter` 与 `AuditAsyncConfig` 核对一致 | 一致 |
| 设备状态模块与时区修复 | `status/`、`DeviceStatusServiceImpl`、`CollectorStatus`、driver `DeviceHealthTracker`/`HeartbeatPublisher` 存在；`DeviceStatusServiceImpl.toTimestamp` 为 `Timestamp.from(value.atZone(ZONE).toInstant())`（`ZONE=Asia/Shanghai`） | 一致 |
| 控制指令类与状态机 | `command/`、`ControlController`、`CommandController`、`DeviceCommandServiceImpl`、`CommandPublisher`、`CommandAckIngestor`、`DeviceCommand`、DTO、`CommandProperties` 存在；`applyAck` 分支与 `applyAck`/`scanAndProcess` SQL 已核对（SUCCESS 不校验 attempt、FAILED 校验 attempt） | 一致 |
| 驱动 `CommandHandler`/`MqttGateway` | `CommandHandler` 10 个单测覆盖去重/错误分类/TTL；`MqttGatewayIntegrationTest` 2 个覆盖 retained 在线/关闭与 `command-handler` ACK；`MqttGateway` 构造命令线程池与关闭顺序已核对 | 一致 |
| `application-test.yaml` 新配置 | 平台测试 yaml 含 device-status 1500/200/1000/50、command 1000/2/100/1000、security/audit、4 个 MQTT 主题；驱动测试 yaml 含 `command-dedup-ttl-ms: 60000`、`heartbeat-interval-ms: 60000` 等 | 一致 |
| 示例配置 `iot-platform/application.example.yaml` | 含 Redis 6380、4 主题、`iot.device-status`、`iot.command`、`iot.security`、`iot.audit` 配置块 | 一致 |
| CI workflow 当前版本 | `ci.yml` paths-ignore `'**.md'`、Temurin `'21'`、矩阵 `[iot-platform, modbus-driver]`、`mvn -B -ntp test`、失败上传 surefire | 一致 |
| GitHub Actions 运行记录 | `gh run list` 核对：`50611480374` success（8dcee35）、`50259574756` success（54cf1af）、`50245671157` failure（2c3c04b，UTC 时区）、`50224231357` success（27dafad）、`50045420440` success（bc95e51）、`50036470523` success（f6baf1d） | 一致 |
| 当前 Docker/端口环境 | 2026-12-21 核对：`my-modbus-sim` Up；`my-mysql`、`my-emqx` Exited(0) 2 days；无 `my-redis`；无 Ryuk/emqx:6.3.3 残留；1502/3306/6379 监听，项目端口未监听 | 一致（快照会变化） |
| 本地数据库与最新 E2E | 2026-12-21 未查询本地库（`my-mysql` 停止）；2026-12-16 后的旧核对只覆盖前 2 个脚本；最新阶段未做本地手工 E2E，仅有 Testcontainers 集成测试证据 | 未验证项已标注 |
| 本次文档提交 | 仅修改 `MIGRATION_HANDOFF_v1.md`；提交/推送在更新完成后执行，SHA 以 `git log -1` 为准 | 待执行后核对 |

核对结论：**安全模块（`27dafad`）、设备在线状态（`2c3c04b` + `54cf1af`）、控制指令生命周期（`8dcee35`）的源码结构、SQL 脚本、测试类/数量、示例与测试配置、CI 运行结果均与交接摘要一致。历史入库质量/Testcontainers/CI 阶段的事实已在 4.2–4.5、6.2.3–6.2.5、7.3 保留。明确未验证项：本地旧库脚本应用与最新阶段本地手工 E2E；不得将集成测试结果表述为本地 Compose 全链路 E2E。**

### 12.3 不确定或丢失信息
- **上下文压缩次数/早期对话原话**：仅可见摘要，无法量化压缩次数；部分早期用户原话仅保留摘要，不能逐字恢复【缺失】。
- **历史 E2E 原始日志/helper**：`/tmp/MqttPublish.java`、`/tmp/iot-quality-*.log`、旧测试日志（`/tmp/ci-*.log`、`/tmp/tc-*.log` 等）为临时文件，可能已清理/重启后不存在；历史 E2E 细节依据当时记录与最终状态【原始文件可能缺失】；2026-12-20 最新全量测试日志路径未在交接中固化，仅保存了测试计数与结论。
- **本地配置/凭据**：未读取本地 `.env` 与两个 `application.yaml`，实际 MySQL 密码、Redis 端口覆盖、MQTT 配置可能与示例不同【不确定】；本次文档未改动它们。
- **本地数据库现状**：2026-12-16 之后未查询；`my-mysql` 2026-12-23 核对时已退出 4 天。旧库是否已执行 `03`–`09`、是否保留历史数据计数、卷名是否仍为 `iot-project_mysql-data` 均未复核【不确定】。
- **最新阶段本地手工 E2E**：平台治理（契约/数据面/控制面/死信）与实时看板仅由 Testcontainers 集成测试与单元测试验证；未在本地 Compose MySQL/EMQX/Redis 上启动最新 jar 做手工联调，未重新打包 jar；旧 jar 为 2026-12-15/16 产物【未验证项】。
- **Docker/端口为时间点快照**：2026-12-23 核对的容器状态、相对运行时长、PID（本机 Redis 7256、3306 的 9372）随后可能变化；`my-modbus-sim` 运行中但 1502 未见监听需重新核对；新会话需重新只读核对【快照】。
- **GitHub Actions 耗时**：run 时间与 job 耗时来自 `gh run list` 的时间戳约数（如 37s/1m22s），依赖 runner 负载；runner 预装 Maven 版本未固定、actions 版本未固定 commit SHA【近似/不确定具体版本】。
- **本次文档提交 SHA**：更新时尚未执行 commit，文档内以 `<本次文档提交>` 占位；提交后以 `git log -1` 为准。
- **部分细节来自源码 grep/抽查**：安全模块各管理接口对 token 吊销/缓存失效的覆盖、审计注解逐方法覆盖，以及旧模块内部某些错误文案，未逐行重读全部实现；本交接以已核对的关键路径与测试行为为准【可能存在未列细节】。

## 13. 新会话开场建议（下一步先做什么）

1. **先读本交接文档 + 只读检查**：
   ```bash
   cd "/c/Users/29307/Desktop/iot-project"
   git status --short --branch
   git log -12 --oneline
   ```
   预期 `HEAD` 为本次交接文档提交（`更新迁移交接文档至最新状态`），其下依次为 `c8bf315`（实时看板 WebSocket）、`b5fa2b3`（死信重放 MySQL 化）、`bc0093c`（状态翻转原子化）、`b622f25`（控制面收敛）、`cd7349c`（DeadLetterStore 抽象）、`9500902`（eventTime 幂等）、`3812d4c`（value 校验/MQTT 重试）、`5d59e68`（契约冻结）、`beb8b64`（上次文档更新）、`8dcee35`（控制指令生命周期）等；`main...origin/main` 同步且工作区干净。
2. 最新代码与文档均已提交推送，不需要重复提交或重复推送。纯文档提交不会触发新 CI；最近一次 CI 为 `c8bf315` 的 run `51257098561` success（208/208）。若继续改代码/配置，推送后通过 `gh run list`/`gh run watch` 查看新 run；推送通道按 2.13（SSH 443 首选、清代理 HTTPS 备选）。
3. 下一阶段需等用户选择并确认方案后再动手：候选项为看板前端 ECharts+阈值告警、看板增强（概览统计/REST 首屏/合并节流）、补齐入库连接故障等业务集成测试、JWT（需确认与现有 Redis Token 的关系）；先预览改动范围与计划。**提交信息不加 `feat:` 前缀，中文动词开头；审核用对话内交互式 diff。**
4. 测试现状与重跑方式：
   - Testcontainers 自包含测试需要 **Docker Desktop 运行**：
     ```bash
     cd "/c/Users/29307/Desktop/iot-project/iot-platform" && mvn -B -ntp test
     cd "/c/Users/29307/Desktop/iot-project/modbus-driver" && mvn -B -ntp test
     ```
   - 预期合计 **208** 个测试（平台 168、驱动 40）；不需要本地 MySQL/EMQX/Redis，也不依赖 8080；时间相关改动建议追加 `-DargLine="-Duser.timezone=UTC"` 专项（如 `DeviceStatusHistoryIntegrationTest`）；
   - 纯单元测试可 `-Dtest=...` 指定；Maven 退出后随机命名 emqx/redis/ryuk 容器等待约 10 秒由 Ryuk 清理，不要手工删除；Maven 本地仓库在 `G:/maven-repo`。
5. 若要本地启动完整链路或做手工 E2E：先征得用户同意并确认 Docker Desktop 已运行；`my-mysql`、`my-emqx` 当前已退出，需在确认后启动并执行缺失的 `sql/03`–`09` 脚本（尤其 `07` 的 event_time NOT NULL 回填与唯一键）；不要操作本机 3306 其他 MySQL 与 6379 本地 Redis；本地配置端口/密码可能与示例不同（`application.yaml` 未读取）；旧 jar 需重新打包才包含新功能；看板 WS 可用 `wscat`/浏览器控制台验证（query token 或首帧 auth）。
6. 保持所有约束：先预览再改、敏感文件不提交、禁止 `docker compose down -v` / 删除数据卷 / 清空历史数据、不操作无关容器、不停止本机 6379 Redis、Windows Java 进程用真实 PID `taskkill //F //PID`、Git Bash 不直接 `curl -d` 中文 JSON、不把 202 说成设备执行成功、不把集成测试说成本地全链路 E2E、不宣称文档提交产生 CI、不让死信终态复活/重放产生新死信、看板不做前端/不新增权限种子/不回压业务、测试/验证后清理临时数据与临时进程。

---

## 精简版交接包（≤800字）

项目 `C:\Users\29307\Desktop\iot-project`（`https://github.com/changmenhaihu/IOT_lhy`，`main`），Java 21 / Spring Boot 3.3.5，模块 `iot-platform`、`modbus-driver`，9 个 SQL 脚本、32 项权限。最新代码提交 `c8bf315`（实时看板 WebSocket 后端），其前 `b5fa2b3`（死信重放 MySQL 化）、`bc0093c`（状态翻转原子化）、`b622f25`（控制面收敛）、`cd7349c`（DeadLetterStore 抽象）、`9500902`（eventTime 幂等）、`3812d4c`（value 校验/MQTT 重试）、`5d59e68`（契约冻结）；本次文档更新位于其上（SHA 见 `git log -1`），已同步 `origin/main`。

已实现：统一响应/分页/OpenAPI；Redis Token/RBAC/审计；心跳/LWT 在线检测与翻转历史；指令 202 下发、ACK 状态机、列表/取消/重试、离线策略；eventTime 幂等入库；死信 MySQL+JSONL 降级、人工重放防循环熔断；`/ws/dashboard` 三类消息推送（订阅过滤、双鉴权、背压，仅后端无前端）。测试 208/208（平台 168、驱动 40）；CI 最新 run `51257098561`（`c8bf315`）成功，`5d59e68`/`b622f25` 历史失败已修复。

环境：Docker 已运行；`my-modbus-sim` 运行中，`my-mysql`/`my-emqx` 退出 4 天，本机 6379 Redis 勿停，dify 16 容器勿动；Maven 仓库 `G:/maven-repo`。本地旧库未确认已应用 `03`–`09` 脚本，最新阶段未做本地手工 E2E。

约束：改文件/提交先对话内 diff 审核确认（本次文档更新已授权）；提交信息中文动词开头不加 feat 前缀；不提交 `.env`、本地 `application.yaml`、死信、`iot-code.jpg`；不删卷/`down -v`/清历史数据；时间参数显式 `Asia/Shanghai`；死信终态不复活、重放不产生新死信；看板不做前端/不新增权限种子/不回压业务；不虚报 CI/E2E；纯文档提交不触发 CI；推送 SSH 443 首选、清代理 HTTPS 备选。

下一步：只读检查仓库；等用户选下一阶段（看板前端+告警、概览/首屏/节流、补齐业务集成测试、JWT 等）并先预览再实现；本地 E2E 需用户确认启动容器并补 SQL。
