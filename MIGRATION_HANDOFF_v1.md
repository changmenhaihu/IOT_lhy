# 迁移交接文档 v1

> 生成/保存时间：2026-12-16  
> 最新状态更新（2026-12-21，控制指令生命周期阶段）：文档已按最新代码与实测结果同步。当前 HEAD 为 `8dcee3591489a7a858aa099e8c1d17d999d2dc22`（短 SHA `8dcee35`，提交说明“新增控制指令生命周期：设备 ACK、超时重试与执行状态查询”），此前依次为 `54cf1af`（时区修复）、`2c3c04b`（设备在线状态）、`27dafad`（安全模块）、`bc95e51`（升级 Java 21）、`f6baf1d`（CI 忽略纯 Markdown）；本地全量测试 94/94（iot-platform 60、modbus-driver 34），UTC 时区专项 `DeviceCommandIntegrationTest` 6/6；GitHub Actions 最新 run `50611480374`（`8dcee35`）已通过，耗时约 1m29s；本地 `main` 与 `origin/main` 同步、工作区干净。本次文档状态更新单独提交并推送（完整 SHA 以 `git log -1` 为准）。
> 历史状态更新（2026-12-17，CI 阶段）：已新增 GitHub Actions CI，提交为 `fe3f0f399b94d4d4e371055751cd21c776037671`（短 SHA `fe3f0f3`，提交说明“新增 GitHub Actions CI”），包含 `.github/workflows/ci.yml` 与 `README.md`；本地按 CI 同命令 `mvn -B -ntp test` 验证两模块 35+13=48 通过（见 6.2.2）；推送后 GitHub Actions 首轮运行（run `50011812148`）已通过。第一次文档状态更新提交 `f54bacd`（已推送 `09a2153..f54bacd`），随后第二次文档补充记录 CI 首跑结果。
> 历史状态更新（2026-12-17，Testcontainers 阶段）：Testcontainers 测试基础设施已提交为 `a00348110375c0ddcd23b21d6e46a1b60792e999`（短 SHA `a003481`，提交说明“新增 Testcontainers 测试基础设施”）；当时两个模块全量 48/48（见 6.2.2）。文档状态更新提交为 `09a2153`（`更新迁移交接文档至最新状态`）。
> 历史状态更新（2026-12-16 15:32）：交接文档 `MIGRATION_HANDOFF_v1.md` 已按用户要求提交为 `d282b79691087160d1c1d926f52e03b7c1219570`（短 SHA `d282b79`，提交说明“新增迁移交接文档”）并推送到 `origin/main`；随后执行两个模块全量 `mvn -B test`，46 个测试全部通过（见 6.2.3）。
> 历史状态更新（2026-12-16 15:31）：入库质量检查代码已由用户审阅，提交为 `02fc348043d536e1b01fe37b8789fd16e3eadbb6`（短 SHA `02fc348`，提交说明“新增入库质量检查”）并推送到 `origin/main`。  
> 标注约定：【代码事实】来自仓库/运行环境；【对话意图】来自此前对话或经预览确认的方案；【不确定】无法由现有证据确认；【缺失】当前没有保留原文或文件。

## 0. 项目/任务一句话

【代码事实】这是一个 **Java 21** + Spring Boot 3.3.5 的工业物联网实践项目 `IOT_lhy`：`modbus-driver` 通过 Modbus TCP 采集设备数据并发布到 EMQX MQTT，同时上报心跳、采集器状态与指令 ACK；`iot-platform` 订阅数据/心跳/采集器状态/指令 ACK 四类主题，执行入库质量校验、批量入库、设备在线状态维护与控制指令生命周期管理，并提供设备/点位/任务管理、历史查询、远程控制、安全认证、RBAC 与操作审计接口。当前最新代码阶段为控制指令生命周期（`8dcee35`）：控制下发返回 `202 Accepted`，`device_command` 落库后发布带 `commandId/attempt/issuedAt/expiresAt` 的指令，平台按 ACK 状态机与超时扫描完成重试/超时/迟到 ACK 收敛，`GET /api/commands/{commandId}` 查询执行状态；本地 94/94 测试通过，GitHub Actions 最新 run `50611480374` 通过。此前安全模块（`27dafad`：Redis Token + RBAC + BCrypt + 操作审计）、设备在线状态（`2c3c04b` + 时区修复 `54cf1af`）、Java 21（`bc95e51`）、CI 路径忽略（`f6baf1d`）、GitHub Actions CI（`fe3f0f3`）、Testcontainers（`a003481`）、入库质量（`02fc348`）与交接文档均已完成并推送。下一阶段候选为 README roadmap 剩余项（实时数据看板与阈值告警、死信重放与管理、OpenAPI/JWT、完整业务集成测试），等待用户确认。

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
  - 控制指令生命周期：设备 ACK、超时重试、迟到 ACK 与执行状态查询（已提交于 `8dcee35`）。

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
- 边界：未知/已删除/禁用设备心跳不误更新；禁用立即离线，重新启用后需平台接收时间晚于禁用 `offline_at` 的新心跳才恢复在线；更新设备不覆盖状态字段；状态只保留最近快照，不保留变更历史。
- 时区修复：`DeviceStatusServiceImpl.toTimestamp` 统一使用 `Timestamp.from(value.atZone(ZoneId.of("Asia/Shanghai")).toInstant())`，修复 UTC 环境下 CI 失败（`54cf1af`）。

### 1.7 当前最新阶段范围（控制指令生命周期，已通过预览确认并已实现）
【对话意图】用户确认了指令生命周期方案，并明确“把 TIMEOUT 更新为实际 SUCCESS/FAILED，并标记 lateAck=1、保留 timeoutAt”，随后说“docker已经启动，上面的方案确认，开始写代码”；完成后要求“确认提交推送”。
【代码事实】提交 `8dcee35`（`33 files changed, 2451 insertions(+), 148 deletions(-)`），包含 `sql/05_command.sql`、平台 `command/`、`DeviceCommandServiceImpl`、`CommandController`/`ControlController` 调整、驱动 `CommandHandler`/`MqttGateway` 调整及集成/单元测试：
- 下发：`POST /api/devices/{deviceId}/points/{pointKey}/control` 依次校验设备启用、点位启用、`writable=true`、任务覆盖、控制值合法与 MQTT 发布端已连接；生成 UUID `commandId`，先插入 `device_command`（`SENT`）再发布 `device/{deviceId}/cmd`，返回 `202 Accepted`（`commandId/deviceId/pointKey/value/status/attempt/topic`）。
- 平台状态机：状态 `SENT/SUCCESS/FAILED/TIMEOUT`；ACK 经 `CommandAckIngestor` 校验后入有界队列（默认 1000），单线程 `command-ack-consumer` 用条件 SQL CAS 更新；`retryable=true` 的 `FAILED` 只记录错误并保持 `SENT` 等待重试；达到最大尝试次数或不可重试失败进入 `FAILED`；扫描任务按 `next_retry_at` 抢占重试（`attempt+1`）或达到上限标记 `TIMEOUT`（`ACK_TIMEOUT`）；`TIMEOUT` 后迟到 ACK 覆盖为实际 `SUCCESS/FAILED`、`lateAck=1` 并保留 `timeoutAt`；`expiresAt = created + ackTimeoutMs * maxAttempts + 5000`。
- 驱动：`command-handler` 单线程有界队列（容量 100）执行；校验过期/点位存在/只读/控制值后写寄存器；永久失败 `COMMAND_EXPIRED/POINT_NOT_FOUND/POINT_READONLY/INVALID_VALUE`，可重试失败 `DEVICE_UNREACHABLE/CHANNEL_BUSY/MODBUS_IO_ERROR`，永久不缓存 `MODBUS_PROTOCOL_ERROR/INTERNAL_ERROR`；`SUCCESS` 与确定性永久失败按 `commandId` 缓存（默认 120s、上限 4096）；无 `commandId` 旧指令记 WARN 丢弃；停机先 drain 指令执行器再发 `OFFLINE/SHUTDOWN`。
- 测试：平台 `DeviceCommandIntegrationTest`（6）、`CommandAckIngestorTest`（3）；驱动 `CommandHandlerTest`（10）、`MqttGatewayIntegrationTest`（2）；`DeviceCommandIntegrationTest` 在 UTC 时区专项 6/6 通过。

### 1.8 后续方向与推荐顺序（尚未实施）
【对话意图】此前讨论的顺序为 Testcontainers → CI → 接口安全 → 设备在线/离线 → 指令 ACK 生命周期 → OpenAPI；前四项已全部完成（安全阶段实际采用 Redis Token 会话而非 JWT，并在同一阶段落地审计）。README roadmap 当前未完成项：
- 实时数据看板（WebSocket + ECharts）与阈值告警；
- 死信数据重放与管理接口；
- OpenAPI 接口文档、JWT 无状态鉴权（当前为 Redis Token 会话）；
- 完整业务集成测试（入库回退/死信、`REGISTRY_UNAVAILABLE`、负缓存等）。
- 其他此前讨论：30 秒配置刷新造成的控制空窗留待封装 WebSocket 时处理；多驱动实例横向扩展放到更后面。下一阶段由用户选择，不得自行开工。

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

## 3. 技术栈、依赖与运行环境

### 3.1 当前机器环境（2026-12-21 文档更新时核对）
- OS：Windows 11，Git Bash shell 环境。
- Java：OpenJDK `21.0.11`（Temurin `21.0.11+10-LTS`）；两个 `pom.xml` 的 `<java.version>` 均为 `21`（`bc95e51` 升级）。
- Maven：Apache Maven `3.9.16`，Maven home `G:\projects\develop\apache-maven-3.9.16`，默认 locale `zh_CN`，platform encoding UTF-8，运行于 Java 21.0.11。
- Docker：Docker Desktop 已运行，Docker Server `29.8.0`，API `1.56`，MinAPI `1.40`。
- 当前容器状态（2026-12-21 只读核对，相对时间会随环境变化）：
  - 项目容器：`my-modbus-sim` 运行中（`Up 4 minutes`）；`my-mysql` `Exited (0) 2 days ago`；`my-emqx` `Exited (0) 2 days ago`；未列出 `my-redis`（此前安全阶段新增 Compose 服务，但当前不在运行列表）。
  - 无关容器：dify `docker-*` 容器 15 个运行中；`ruoyi-mysql`（`Exited (0) 19 hours ago`）、`cache-demo-redis`（`Exited (0) 6 weeks ago`）等不属于本项目，一律不要操作。
  - Testcontainers 残留：未发现 `testcontainers/ryuk` 或随机 `emqx/emqx:6.3.3` 测试容器，Ryuk 已清理。
- 当前端口（2026-12-21 实测）：`1502` 监听（`my-modbus-sim`）；`3306` 监听（非本项目 Compose 的本地/其他服务占用）；`127.0.0.1:6379` 监听（本机 `redis-server`，本次源 PID 显示为 7004，实际 PID 以系统查询为准，禁止停止）；项目端口 `1883`、`18083`、`3307`、`6380`、`8080`、`8081` 当前未见监听。历史上 2026-12-16 8080 曾由无关项目 `TomShopApplication` 占用，现已不再监听。
- 镜像/版本：本地 `my-emqx` 版本此前确认为 `6.3.3`；Testcontainers 使用 `mysql:8.0`、`emqx/emqx:6.3.3`、`redis:7`、`testcontainers/ryuk:0.12.0`。
- 其他：Python 3.13 缺少 `paho.mqtt.client` 与 PyYAML；CI 的 `ci.yml` 本地语法校验曾使用 SnakeYAML 2.2 jar + `java` 单文件程序（`YAML_OK`）。
- 说明：本地数据库自 2026-12-16 停写前只读查询后未再查询；期间 `my-mysql` 已停止运行，不能把历史数据状态当作当前实时状态。

### 3.2 Maven 依赖
【代码事实】`iot-platform/pom.xml`：
- parent：`org.springframework.boot:spring-boot-starter-parent:3.3.5`
- Java：`<java.version>21</java.version>`
- 属性：`<testcontainers.version>1.21.4</testcontainers.version>`（覆盖 Boot 3.3.5 默认管理的 1.19.8；Docker 29 要求 API ≥ 1.40）、`<mybatis-plus.version>3.5.9</mybatis-plus.version>`、`<mapstruct.version>1.6.3</mapstruct.version>`、`<lombok-mapstruct-binding.version>0.2.0</lombok-mapstruct-binding.version>`。
- 依赖：
  - `spring-boot-starter-jdbc`、`spring-boot-starter-web`、`spring-boot-starter-validation`
  - `spring-boot-starter-data-redis`、`spring-boot-starter-aop`、`org.springframework.security:spring-security-crypto`
  - `com.mysql:mysql-connector-j`（runtime）
  - `spring-boot-starter-test`、`spring-boot-testcontainers`、`org.testcontainers:junit-jupiter`、`org.testcontainers:mysql`（test）
  - `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5`
  - `com.baomidou:mybatis-plus-spring-boot3-starter:3.5.9`、`com.baomidou:mybatis-plus-jsqlparser:3.5.9`（分页插件 3.5.9+ 需独立引入）
  - `org.mapstruct:mapstruct:1.6.3`、`org.projectlombok:lombok`（optional）
- build：`<testResources>` 在 `src/test/resources` 之外，把 `${project.basedir}/../sql` 复制到测试 classpath 的 `db/`（容器初始化复用仓库 5 个 SQL 脚本）；`maven-compiler-plugin` 配置 `lombok`、`lombok-mapstruct-binding`、`mapstruct-processor` 注解处理器。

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
- 数据库：MySQL `iot_platform`，SQL 脚本共 5 个：
  - `sql/schema.sql`：建库与 `device_data`；
  - `sql/02_device_task.sql`：`device`、`device_point`、`collection_task` 与 `sim-01` 示例数据；
  - `sql/03_security.sql`：`sys_user`、`sys_role`、`sys_permission`、`sys_user_role`、`sys_role_permission`、`sys_operate_log` 及 29 项权限、内置角色/管理员种子（`27dafad` 新增）；
  - `sql/04_device_status.sql`：`device` 在线/采集健康/离线字段与索引、`collector_status` 表，幂等（`2c3c04b` 新增）；
  - `sql/05_command.sql`：`device_command` 表及重试/设备时间索引，幂等（`8dcee35` 新增）。
- 已有旧库升级：至少需执行 `sql/04_device_status.sql` 与 `sql/05_command.sql`（若尚无安全表还需 `sql/03_security.sql`）；所有脚本可重复执行。

## 4. 仓库信息：URL/分支/commit/未提交改动

### 4.1 最新提交状态（2026-12-21 文档更新时核对）
- 当前分支 `main`，跟踪 `origin/main`；最新已同步的代码提交 `8dcee35`（`新增控制指令生命周期：设备 ACK、超时重试与执行状态查询`，2026-12-20 18:08:21 +0800）。
- 与 `origin/main` 同步：`git rev-list --left-right --count origin/main...HEAD` 为 `0 0`；`git status -sb` 显示 `## main...origin/main` 且工作区干净。
- 推送记录：`54cf1af..8dcee35  main -> main`。
- 本次仅更新本交接文档会形成新的文档提交；提交推送后以 `git log -2 --oneline` 为准。
- 最近 6 次提交（新→旧；详细信息见 4.6–4.11）：
  - `8dcee35` 2026-12-20 18:08:21 +0800 `新增控制指令生命周期：设备 ACK、超时重试与执行状态查询`（33 files, +2451/-148）
  - `54cf1af` 2026-12-18 16:44:44 +0800 `修复设备状态时间参数时区不一致导致 CI 失败`（1 file, +1/-1）
  - `2c3c04b` 2026-12-18 15:08:38 +0800 `新增设备在线状态检测：心跳、MQTT 遗嘱与采集健康上报`（38 files, +2303/-46）
  - `27dafad` 2026-12-18 12:22:30 +0800 `新增安全模块：Redis Token 鉴权、RBAC 与操作审计`（68 files, +2847/-31）
  - `bc95e51` 2026-12-17 19:46:24 +0800 `升级 Java 版本至 21`（4 files, +6/-6）
  - `f6baf1d` 2026-12-17 18:55:35 +0800 `CI 忽略纯 Markdown 变更`（1 file, +4）
- 历史推送记录（2026-12-17 及更早）：`f54bacd..<CI 文档提交> main -> main`、`09a2153..f54bacd main -> main`、`726ea02..09a2153 main -> main`、`d282b79..726ea02 main -> main`、`02fc348..d282b79 main -> main`、`ebc09ea..02fc348 main -> main`。
- 工作区状态：已跟踪文件仅本次文档修改，无未跟踪敏感文件；`MIGRATION_HANDOFF_v1.md` 已纳入 Git 跟踪。
- 更早历史提交（保留）：`f54bacd` `更新迁移交接文档至最新状态`、`fe3f0f3` `新增 GitHub Actions CI`、`09a2153` `更新迁移交接文档至最新状态`、`a003481` `新增 Testcontainers 测试基础设施`、`726ea02` `更新迁移交接文档至最新状态`、`d282b79` `新增迁移交接文档`、`02fc348` `新增入库质量检查`、`ebc09ea` `新增控制值范围与任务覆盖校验`、`76a21f8` `支持按设备点位路由控制指令`、`cff55aa` `新增设备点位任务管理与点位过滤查询`、`a8c4b60` `使用命名卷持久化 MySQL 数据`、`12aa5f4` `支持点位标识入库与多设备数据订阅`、`0e22177` `整理驱动与平台代码`、`f32dd19` `重构驱动侧配置加载与多任务采集调度`、`47ee402` `添加采集配置快照接口`。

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

## 5. 关键文件、目录、入口、配置

### 5.1 项目结构
```text
C:\Users\29307\Desktop\iot-project\
├── .env                    # 本地环境变量，Git 忽略，内容未读取
├── .env.example            # MYSQL_ROOT_PASSWORD=123456
├── .github/workflows/ci.yml
├── .gitignore
├── README.md               # 当前能力/接口/配置/限制/路线图（8dcee35 已同步控制指令）
├── MIGRATION_HANDOFF_v1.md # 本交接文档
├── docker-compose.yaml     # emqx / mysql / redis(6380) / modbus-sim
├── sql/
│   ├── schema.sql          # 建库 + device_data
│   ├── 02_device_task.sql  # device / device_point / collection_task + 种子数据
│   ├── 03_security.sql     # 用户/角色/权限/操作日志 + RBAC 种子
│   ├── 04_device_status.sql# 设备在线/采集健康字段与 collector_status
│   └── 05_command.sql      # device_command 指令生命周期表
├── iot-platform/
│   ├── pom.xml
│   ├── src/main/java/org/lhy/iotplatform/
│   │   ├── DataSubscriber.java / IotPlatformApplication.java
│   │   ├── annotation/     # @RequirePerm、@OperateLog
│   │   ├── audit/          # OperateLogAspect、AuditLogAsyncWriter、AuditLogDTO、AuditModule
│   │   ├── command/        # CommandPublisher、CommandAckIngestor
│   │   ├── config/         # Ingest/Quality/Mqtt/DeviceStatus/Command/Security/AuditAsync/MybatisPlus 配置
│   │   ├── controller/     # Auth/User/Role/Permission/AuditLog/Device/Point/Task/CollectorConfig/Data/Control/Command
│   │   ├── convert/ dto/ entity/ mapper/ service/ ...
│   │   ├── deadletter/ ingest/ validation/
│   │   ├── security/       # TokenService、AuthFilter、PermissionInterceptor、SecurityConfig/Properties 等
│   │   └── status/         # DeviceStatusIngestor
│   ├── src/main/resources/application.example.yaml
│   ├── src/main/resources/application.yaml   # 本地配置，Git 忽略
│   └── src/test/...        # 12 个测试类 + support/AbstractIntegrationTest + application-test.yaml
└── modbus-driver/
    ├── pom.xml
    ├── src/main/java/org/lhy/modbusdriver/
    │   ├── CollectorRuntime.java / ModbusDriverApplication.java / ModbusTest.java
    │   ├── collector/      # ConfigLoader、TaskScheduler/Executor、ConnectionManager、TaskRegistry、
    │   │                   # PointDecoder/Encoder、CommandHandler、DeviceHealthTracker、HeartbeatPublisher、MqttGateway
    │   ├── config/         # CollectorProperties、MqttProperties、RestClientConfig
    │   └── dto/            # collector/CollectorConfigResponse、command/PointControlCommand、command/CommandAck
    ├── src/main/resources/application.example.yaml / application.yaml（后者 Git 忽略）
    └── src/test/...        # 9 个测试类 + support/AbstractIntegrationTest + application-test.yaml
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
- 最新模块：安全/审计（`27dafad`）
  - `security/TokenService`：Redis key `token:{token}`、`user:tokens:{userId}`、`perm:user:{userId}`；Token 为 32 位十六进制 UUID；访问时滑动续期 `token-ttl-seconds`（默认 7200s）；`getPermKeys` 缓存权限并以 `perm-cache-ttl-seconds`（默认 1800s）过期；`removeToken`、`kickOutAll`（删用户全部 token、token 集合与权限缓存）、`evictPermCache(s)`。
  - `security/AuthFilter`：`FilterRegistrationBean` 注册到 `/*`、order 1、仅 `DispatcherType.REQUEST`；白名单仅 `POST /api/auth/login` 与 `GET /api/collector/config`；解析 `Authorization: Bearer <token>`（兼容裸 token）；缺失/无效 token 返回 401；Redis `DataAccessException` 返回 503；解析成功后把 `AuthAttributes`（userId/username/permKeys 等）写入请求属性。
  - `security/PermissionInterceptor` + `@RequirePerm`：拦截器注册 `/**`，方法/类未标注解直接放行，否则校验权限集合，不足返回 403 “权限不足，禁止访问”。
  - `security/SecurityConfig`：注册上述过滤器/拦截器 + `BCryptPasswordEncoder`。
  - `AuthServiceImpl`/`AuthController`：登录校验 BCrypt，失败 401 “用户名或密码错误”，禁用 403 “账号已被禁用”；`GET /api/auth/me` 返回用户与 `permList`；改密校验确认密码、新旧不同、旧密码匹配，更新 BCrypt 后 `kickOutAll` 使旧 Token 全部失效；RBAC 管理变更（用户禁用、角色/权限分配、权限修改）按实现吊销 token 与清缓存。
  - `audit/OperateLogAspect`：`@Around("@annotation(...OperateLog)")`，为每次请求生成 `logId`（UUID），采集 URI/方法/转发头/IP/用户、请求参数与响应结果（各截断 4000）、异常信息（截断 1000）、耗时、成功标记，交给异步 writer。
  - `audit/AuditLogAsyncWriter`：`auditLogExecutor` 线程池写入 `sys_operate_log`，`DuplicateKeyException` 按 `log_id` 唯一键幂等忽略；`config/AuditAsyncConfig` 默认 core 2、max 8、queue 200、`CallerRunsPolicy`、关闭 await 10s。
  - 403（权限拦截）与登录失败不记入操作审计；写操作控制器方法（登录/改密、用户/角色/权限管理、设备/点位/任务写操作、控制指令下发）标注 `@OperateLog`。
- 最新模块：设备在线状态（`2c3c04b` + `54cf1af` 时区修复）
  - `status/DeviceStatusIngestor`：`ZONE=Asia/Shanghai`；校验心跳 `deviceId` 与主题一致、`collectorId` 非空、`timestamp>0`；`pendingHeartbeats` 按设备合并仅保留最新心跳，再有界 `ArrayBlockingQueue`（容量默认 10000）作为消费信号；心跳满时丢弃该信号并移除待处理设备，WARN 10s 节流；采集器状态事件校验主题采集器 ID 等字段；单线程 `device-status-consumer` 批量（默认 200）消费并调用 `DeviceStatusService`，`stop()` join 2000ms。
  - `service/impl/DeviceStatusServiceImpl`：`ZONE=Asia/Shanghai`；`toTimestamp` 用 `Timestamp.from(value.atZone(ZONE).toInstant())`；SQL 批量条件更新：
    - 心跳：`online=1, reachable=?, last_collect_success_at=?, last_heartbeat_at=received, collector_id=?, offline_reason=NULL`，条件 `device_id=? AND enabled=1 AND (offline_at IS NULL OR offline_at<=received) AND (last_heartbeat_at IS NULL OR last_heartbeat_at<=received)`；
    - 采集器离线：按 `collector_id` 与 `last_heartbeat_at<=received` 批量下线并更新 `offline_at/offline_reason`；
    - 禁用：`markDisabled` 立即离线（`DISABLED`）；超时扫描：`@Scheduled(fixedDelayString="${iot.device-status.check-interval-ms:5000}")`，默认阈值 `heartbeat-timeout-ms=30000`，超时设备置离线 `HEARTBEAT_TIMEOUT`。
    - 采集器状态：`collector_status` 主键 `collector_id`，事件 `statusTimestamp < existing.statusTime` 视为陈旧丢弃；`OFFLINE` 仅保留 `LWT/SHUTDOWN`，其他归 `COLLECTOR_OFFLINE`；`ONLINE` 空原因归 `CONNECTED`；在线不覆盖设备状态为在线，只记录采集器状态；设备更新接口不覆盖在线状态字段；未知/禁用/已删除设备心跳忽略；重新启用后需等待禁用 `offline_at` 之后的新心跳才可上线。
  - `status/DeviceStatusIngestor` 与 `DeviceStatusService` 之外，`Device` 实体新增 `online/reachable/lastHeartbeatAt/lastCollectSuccessAt/offlineAt/offlineReason/collectorId`，`CollectorStatus` 实体对应 `collector_status`。
- 最新模块：控制指令生命周期（`8dcee35`）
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
  - `IngestMessageValidator`
    - 注入 `ObjectMapper`、`IngestDeviceRegistry`。
    - `validate(String topicDeviceId, String json)` 顺序：
      1. `json == null || json.isBlank()` → `INVALID_JSON`；
      2. Jackson 解析异常或 `dto == null` → `INVALID_JSON`；
      3. `DeviceDataConvert.toEntity(dto)`（`pointKey` 缺失/空白回退 `value`，`pointKey` 在此处 `trim()`）；
      4. `deviceId = data.getDeviceId() == null ? null : data.getDeviceId().trim()`；
      5. `deviceId` 为 `null` 或空 → `INVALID_DEVICE_ID`；
      6. `topicDeviceId == null || !deviceId.equals(topicDeviceId)` → `DEVICE_MISMATCH`；
      7. `deviceRegistry.check(deviceId, pointKey)` 非空 → 转发对应拒绝原因；
      8. 通过后设置 `data.setDeviceId(deviceId)`、`data.setReceivedAt(LocalDateTime.now(ZoneId.of("Asia/Shanghai")))`，返回 accepted。
  - `IngestQualityMonitor`
    - `WARN_INTERVAL_MS = 60_000L`，`MAX_THROTTLE_KEYS = 10_000`。
    - `AtomicLong accepted`、`AtomicLongArray rejected`、`ConcurrentHashMap<String, ThrottleState> throttle`。
    - `recordAccepted()` 计数；`recordRejected(result)` 按原因计数并按 `reason.name() + '|' + deviceId + '|' + pointKey` 节流（`deviceId` 空白/`null` 时用 `topicDeviceId`），首次或间隔 ≥60s 输出 WARN 并携带 `suppressed` 后清零；否则累加 `suppressed`。
    - WARN 原文格式：`入库数据被拒绝 reason={} deviceId={} pointKey={} topicDeviceId={} value={} suppressed={}`。
    - `@Scheduled(fixedDelayString = "${iot.ingest.quality.summary-interval-ms:60000}") logSummary()`：输出区间增量 INFO，无增量不打印；格式 `入库质量汇总 accepted={} rejected={} details={}`，无拒绝时 `details=none`，否则类似 `UNKNOWN_POINT=2`。
  - `IngestRejectionReason` 枚举顺序：
    `INVALID_JSON, INVALID_DEVICE_ID, DEVICE_MISMATCH, UNKNOWN_DEVICE, DEVICE_DISABLED, UNKNOWN_POINT, POINT_DISABLED, REGISTRY_UNAVAILABLE`。
  - `IngestValidationResult` record：
    `(DeviceData data, IngestRejectionReason reason, String topicDeviceId, String deviceId, String pointKey, Double metricValue)`；`accepted()` 判断 `data != null`；静态工厂 `accepted(...)`、`rejected(...)`。
- `org.lhy.iotplatform.service.DeviceDataService`
  - 接口签名已改为：`void onMessage(String topicDeviceId, String json);`。
  - 历史查询：`List<DeviceData> getRecentData(String deviceId, String pointKey, Instant from, Instant to, int limit)`。
- `org.lhy.iotplatform.service.impl.DeviceDataServiceImpl`
  - `onMessage(topicDeviceId, json)`：调用 `messageValidator.validate(...)`；拒绝 → `qualityMonitor.recordRejected(result)` 后直接 return；通过 → `qualityMonitor.recordAccepted()` 后 `enqueue(new BufferedData(result.data(), 0))`。
  - 原有 `parse(String json)` 与 `ObjectMapper` 依赖已从本类移除；JSON 解析迁移到 `IngestMessageValidator`。
  - 原有 `flush()`、批量入库、重试、死信逻辑保留：
    - `@Scheduled(fixedDelayString = "${iot.ingest.flush-interval-ms:500}")`；
    - `ConcurrentLinkedQueue<BufferedData>` + `queueLock` + `bufferSize`；
    - 队列容量默认 10000，超额时淘汰最旧数据并调用 `DeadLetterWriter.write(..., "QUEUE_OVERFLOW", ...)`；
    - `TransactionTemplate.executeWithoutResult` 包住 `saveBatch`；
    - 连接类异常（SQLState `08`、`SQLTransientConnectionException`、`SQLNonTransientConnectionException`、`SQLTimeoutException`、`SocketTimeoutException`、`ConnectException`）整批回队，指数退避 `retryBaseBackoffMs` 默认 1000 至 `retryMaxBackoffMs` 默认 30000，带 ±20% 抖动；
    - 数据类异常逐条 `save`，失败记录重试次数累加，`attempts < recordMaxAttempts`（默认 3）回队，达到上限写死信；errorType 识别 `DATA`（`DataTruncation` / `SQLDataException` / `SQLIntegrityConstraintViolationException` / SQLState 22/23）或 `UNKNOWN`；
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
- 死信与异常处理：
  - `DeadLetterWriter.write(data, attempts, errorType, error)`：写入 `iot.ingest.dead-letter-dir` 下 `yyyy-MM-dd.jsonl`；entry 字段 `failedAt`、`errorType`、`error`、`attempts`、`payload{deviceId, pointKey, metricValue, receivedAt}`；方法 `synchronized`。
  - `GlobalExceptionHandler`：`ApiException`、参数校验、约束冲突、请求体不可读（返回 `400` “请求体格式错误”）、类型不匹配、数据约束冲突（`409`）、未知异常（`500`）统一转 `ApiError`。

### 5.3 平台 REST API 清单（代码中存在，最新）
- 认证：`POST /api/auth/login`（白名单）、`POST /api/auth/logout`（204）、`GET /api/auth/me`、`POST /api/auth/changePassword`（204）。除白名单 `POST /api/auth/login`、`GET /api/collector/config` 外均需 `Authorization: Bearer <token>`（或裸 token），缺失/无效 401、Redis 不可用 503、权限不足 403。
- 用户：`GET/POST /api/users`、`PUT/DELETE /api/users/{userId}`、`PUT /api/users/{userId}/roles`（204）；权限 `user:view/add/update/delete/assignRole`。
- 角色：`GET/POST /api/roles`、`PUT/DELETE /api/roles/{roleId}`、`PUT /api/roles/{roleId}/permissions`（204）；权限 `role:view/add/update/delete/assignPerm`。
- 权限：`GET/POST /api/permissions`、`PUT/DELETE /api/permissions/{permId}`；权限 `perm:view/add/update/delete`。
- 审计日志：`GET /api/audit/logs`（分页查询，`log:view`）。
- 设备：`GET/POST /api/devices`、`GET/PUT/DELETE /api/devices/{deviceId}`（DELETE 支持 `cascade`，默认 `false`）；权限 `device:view/add/update/delete`。设备响应含在线/可达/离线原因/采集器 ID 等状态字段；更新接口不覆盖这些状态字段；禁用设备立即标记离线。
- 点位：`GET/POST /api/devices/{deviceId}/points`、`PUT/DELETE /api/devices/{deviceId}/points/{pointKey}`；权限 `point:view/add/update/delete`。
- 采集任务：`GET/POST /api/devices/{deviceId}/tasks`、`PUT/DELETE /api/devices/{deviceId}/tasks/{taskId}`；权限 `task:view/add/update/delete`。
- 配置快照：`GET /api/collector/config`（白名单，供驱动拉取）。
- 历史数据：`GET /api/devices/{deviceId}/data`，可选 `pointKey`、`from`、`to`、`limit`（默认 100，上限 500）；权限 `data:view`。
- 控制指令：`POST /api/devices/{deviceId}/points/{pointKey}/control`（202，权限 `control:execute`，请求体 `{"value": ...}`，返回 `PointControlResponse`）；`GET /api/commands/{commandId}`（权限 `control:execute`，返回 `CommandStatusResponse`，不存在 404）。
- 内置 RBAC 种子：`admin` 拥有全部 29 项权限（`admin/admin123`）；`operator` 拥有 `device:view, point:view, task:view, data:view, control:execute`。完整 29 项权限清单见 `sql/03_security.sql` 与 README。
- 审计说明：写操作（用户/角色/权限/设备/点位/任务增删改、分配角色/权限、控制指令下发、登录成功后改密等标注 `@OperateLog` 的方法）异步记录 `sys_operate_log`；403 权限拒绝与登录失败不记录。
- 响应约定：管理接口成功响应直接返回实体/DTO JSON（创建 201、删除/登出/改密/分配 204），未包统一 `code/message/data`；错误由 `GlobalExceptionHandler` 返回 `ApiError`。

### 5.4 驱动侧关键文件（最新，含 `2c3c04b`/`8dcee35` 增强）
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
  - MQTT options：automaticReconnect、连接超时 5s、keepAlive 30s、遗嘱 retained QoS 1：`OFFLINE/LWT/statusEpochMs`；
  - 单线程命令执行器 `ThreadPoolExecutor(1,1,0, ArrayBlockingQueue(100), thread "command-handler", AbortPolicy)`；`onCommand` 解析 `device/{id}/cmd` 设备号后提交命令处理，队列满/已关闭丢弃并 WARN；
  - 状态发布使用独立单线程 `collector-status-publisher`，`publish` + `waitForCompletion(3000ms)`；
  - `close()`：先关闭命令执行器（`awaitTermination(shutdownJoinTimeoutMs)`，超时 `shutdownNow()`），标记 closed，关闭状态执行器（2s），再发布 retained `OFFLINE/SHUTDOWN`（timestamp 当前时间），最后 `disconnect/close`；
  - 心跳 payload：`deviceId, collectorId, timestamp, modbusReachable, lastCollectSuccessAt`（不可达时显式 null）。
- 其他关键类：`CollectorConfigLoader`、`CollectorTaskExecutor`、`TaskRegistry`、`TaskRuntime`、`PointDecoder`、`PointEncoder`、`DeviceConnectionManager`；配置类 `CollectorProperties`、`MqttProperties`。
- 驱动默认配置（`CollectorProperties` / `application.example.yaml`）：
  - `iot.collector.id=collector-01`、`config-url=http://localhost:8080/api/collector/config`、`refresh-interval-ms=30000`、`heartbeat-interval-ms=10000`、`request-timeout-ms=3000`、`device-lock-wait-ms=1000`、`scheduler-pool-size=4`、`shutdown-join-timeout-ms=6000`、`reconnect-base-backoff-ms=1000`、`reconnect-max-backoff-ms=30000`、`command-dedup-ttl-ms=120000`；
  - MQTT：`broker-url=tcp://localhost:1883`、`client-id=modbus-driver-01`、`qos=1`。

### 5.5 配置示例文件（最新）
- `iot-platform/src/main/resources/application.example.yaml`：
  - `spring.datasource.url=jdbc:mysql://127.0.0.1:3307/iot_platform?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true`，`username: root`，`password: ${MYSQL_ROOT_PASSWORD:123456}`，`driver-class-name: com.mysql.cj.jdbc.Driver`
  - `spring.data.redis`：`host: ${REDIS_HOST:localhost}`、`port: ${REDIS_PORT:6380}`
  - `mybatis-plus.configuration.map-underscore-to-camel-case: true`
  - `iot.mqtt`：`broker-url: tcp://localhost:1883`、`subscriber-client-id: iot-platform-sub`、`publisher-client-id-prefix: platform-publisher-`、`data-topic: device/+/data`、`heartbeat-topic: device/+/heartbeat`、`collector-status-topic: collector/+/status`、`command-ack-topic: device/+/cmd/ack`、`qos: 1`
  - `iot.device-status`：`heartbeat-timeout-ms: 30000`、`check-interval-ms: 5000`、`queue-capacity: 10000`、`batch-size: 200`
  - `iot.command`：`ack-timeout-ms: 5000`、`max-attempts: 3`、`scan-interval-ms: 1000`、`ack-queue-capacity: 1000`
  - `iot.ingest`：`batch-size: 100`、`flush-interval-ms: 500`、`retry-base-backoff-ms: 1000`、`retry-max-backoff-ms: 30000`、`record-max-attempts: 3`、`queue-capacity: 10000`、`dead-letter-dir: data/dead-letter`
  - `iot.ingest.quality`：`refresh-interval-ms: 30000`、`negative-cache-ttl-ms: 5000`、`summary-interval-ms: 60000`
  - `iot.security`：`token-ttl-seconds: 7200`、`perm-cache-ttl-seconds: 1800`
  - `iot.audit`：`core-size: 2`、`max-size: 8`、`queue-capacity: 200`
- `modbus-driver/src/main/resources/application.example.yaml`：
  - `iot.collector`：`id: collector-01`、`config-url: http://localhost:8080/api/collector/config`、`refresh-interval-ms: 30000`、`heartbeat-interval-ms: 10000`、`request-timeout-ms: 3000`、`device-lock-wait-ms: 1000`、`scheduler-pool-size: 4`、`shutdown-join-timeout-ms: 6000`、`reconnect-base-backoff-ms: 1000`、`reconnect-max-backoff-ms: 30000`、`command-dedup-ttl-ms: 120000`
  - `iot.mqtt`：`broker-url: tcp://localhost:1883`、`client-id: modbus-driver-01`、`qos: 1`
- 两个项目的 `application.example.yaml` 都不会被 Spring Boot 自动加载；只有复制/重命名为本地 `application.yaml` 才生效。本地 `application.yaml` 已存在，禁止覆盖，禁止提交。已有本地配置如缺少新模块配置项，需自行补充（本会话未读取/修改本地 `application.yaml`）。

### 5.6 测试基础设施（Testcontainers，最新）
- `iot-platform/src/test/java/org/lhy/iotplatform/support/AbstractIntegrationTest.java`
  - `@SpringBootTest` + `@ActiveProfiles("test")`；静态单例容器（`MYSQL`、`EMQX`、`REDIS` 一起启动）：
    - `MYSQL`：`MySQLContainer`，`mysql:8.0`，库 `iot_platform`，用户名/密码 `test`/`test`，`TZ=Asia/Shanghai`；用 `MountableFile.forClasspathResource` 把 5 个脚本挂载到容器初始化目录：`db/schema.sql`→`01_schema.sql`、`db/02_device_task.sql`→`02_device_task.sql`、`db/03_security.sql`→`03_security.sql`、`db/04_device_status.sql`→`04_device_status.sql`、`db/05_command.sql`→`05_command.sql`（不用 `withInitScript`，原因见 9.1）。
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
  - 平台测试类：`IotPlatformApplicationTests`（`contextLoads`、`testcontainersProvideDatabaseAndBroker`）、`DataSubscriberTest`（4 主题提取）、`SecurityIntegrationTest`（6）、`DeviceStatusIntegrationTest`（3）、`DeviceCommandIntegrationTest`（6）、`DeviceStatusIngestorTest`（4）、`CommandAckIngestorTest`（3）、入库/校验单测（7+6+4+7+8）。共 60 个用例。
- `modbus-driver/src/test/java/org/lhy/modbusdriver/support/AbstractIntegrationTest.java`
  - `@SpringBootTest` + `@ActiveProfiles("test")`；
  - 静态 `EMQX`（`emqx/emqx:6.3.3`，同平台侧）；静态 JDK `HttpServer` 配置桩绑定 `127.0.0.1:0`，`/api/collector/config` 返回 `{"version":"test-empty","generatedAt":"2026-12-16T00:00:00Z","devices":[]}`，`synchronized` 统计 `CONFIG_REQUEST_COUNT`；
  - `@DynamicPropertySource` 注入 `iot.mqtt.broker-url` 与 `iot.collector.config-url=http://127.0.0.1:<随机端口>/api/collector/config`。
  - `modbus-driver/src/test/resources/application-test.yaml`：`spring.application.name: modbus-driver`；`iot.collector.id: test-collector-01`、`config-url: http://127.0.0.1:18080/api/collector/config`（占位被覆盖）、`refresh-interval-ms: 300000`、`heartbeat-interval-ms: 60000`、`request-timeout-ms: 3000`、`device-lock-wait-ms: 1000`、`scheduler-pool-size: 4`、`shutdown-join-timeout-ms: 6000`、`reconnect-base-backoff-ms: 1000`、`reconnect-max-backoff-ms: 30000`、`command-dedup-ttl-ms: 60000`；`iot.mqtt.broker-url: tcp://127.0.0.1:1883`（占位）、`client-id: modbus-driver-test`、`qos: 1`。
  - 驱动测试类：`ModbusDriverApplicationTests`（3：`contextLoads`、`testcontainersProvideBrokerAndConfigStub`、`runtimePublishesRetainedCollectorOnlineStatus`）、`MqttGatewayIntegrationTest`（2）、`CommandHandlerTest`（10）、`CollectorTaskExecutorTest`（3）、`DeviceHealthTrackerTest`（2）、`HeartbeatPublisherTest`（1）、`MqttGatewayTest`（2）、`PointDecoderTest`（6）、`PointEncoderTest`（5）。共 34 个用例。
- 构建与清理：
  - `iot-platform/pom.xml` 的 `<testResources>` 把 `${project.basedir}/../sql` 复制到 `target/test-classes/db/`（含全部 5 个脚本）；
  - 测试不改动本地库、`iot-platform/data`、死信目录；容器使用随机映射端口，与 Compose 端口/命名卷互不影响；
  - 容器由 Testcontainers Ryuk 自动清理，Maven 退出后数秒内可能仍可见，约 10 秒内自动消失，不要手工删除。

### 5.7 GitHub Actions CI（当前版本，`fe3f0f3` 起经 `f6baf1d`/`bc95e51` 更新）
- 文件：`.github/workflows/ci.yml`。
- 触发：`push` 到 `main`、`pull_request` 到 `main`（两者均 `paths-ignore: ['**.md']`，纯 Markdown 变更不触发），以及 `workflow_dispatch`。
- 权限与并发：`permissions: contents: read`；`concurrency: group: ci-${{ github.workflow }}-${{ github.ref }}, cancel-in-progress: true`。
- Job：`test`，显示名 `test (${{ matrix.module }})`，`runs-on: ubuntu-latest`，`timeout-minutes: 20`，`strategy.fail-fast: false`，矩阵 `module: [iot-platform, modbus-driver]`；`defaults.run.working-directory: ${{ matrix.module }}`。
- Steps：
  1. `actions/checkout@v4`；
  2. `actions/setup-java@v4`：`distribution: temurin`、`java-version: '21'`、`cache: maven`、`cache-dependency-path: '**/pom.xml'`；
  3. `Run tests`：`mvn -B -ntp test`；
  4. `Upload surefire reports`：仅 `if: failure()`，`actions/upload-artifact@v4`，`name: surefire-${{ matrix.module }}`，`path: ${{ matrix.module }}/target/surefire-reports/`，`if-no-files-found: ignore`。
- 设计理由：`ubuntu-latest` 预装 Docker，Testcontainers 可直接启动 MySQL / EMQX / Redis，无需 service 容器或本地 Compose；JDK 21 与两个 `pom.xml` 的 `java.version=21` 一致；矩阵并行且互不掩盖失败；失败时保留 Surefire 报告便于排查；未引入 Maven Wrapper（沿用 runner 预装 Maven，版本未固定）。
- README 变更：标题下有 CI 徽章；“已知限制”和路线图持续同步（README 现为权威行为/接口/配置/限制/路线图文档）。
- 最近 GitHub Actions 运行记录（`gh run list`，2026-12-21 核对；时间均为 UTC 约数）：
  - `50611480374` head `8dcee35` `success`，`2026-12-20T10:08:23Z`–`10:09:52Z`（约 1m29s），标题 `新增控制指令生命周期：设备 ACK、超时重试与执行状态查询`；job `test (modbus-driver)` 约 37s、job `test (iot-platform)` 约 1m22s。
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

# 初始化数据库（按顺序执行全部 5 个脚本；已有旧库也需补执行缺失脚本）
for f in sql/schema.sql sql/02_device_task.sql sql/03_security.sql sql/04_device_status.sql sql/05_command.sql; do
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
说明：`sql/04_device_status.sql`、`sql/05_command.sql` 为幂等脚本，可重复执行；`sql/03_security.sql` 若安全表已存在需确认幂等/跳过。本地 `.env` 的密码可能与示例 `123456` 不同，实际以本地环境为准。

### 6.2 单元测试与全量测试结果

#### 6.2.1 全量测试（2026-12-20 最新结果，控制指令阶段，Testcontainers 自包含）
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

最新阶段集成测试覆盖：
- `SecurityIntegrationTest`（6）：配置接口白名单/设备接口鉴权、登录-me-登出、operator 只读不可写、改密使旧 token 失效、审计异步记录成功与失败、admin RBAC CRUD 与缓存失效。
- `DeviceStatusIntegrationTest`（3）：心跳上线/可达性/超时离线、采集器状态时间序与设备下线、禁用/重启用/删除边界。
- `DeviceCommandIntegrationTest`（6）：202 发布与成功 ACK 完成、无 ACK 重试到超时后迟到成功覆盖、可重试失败记录并重试成功、永久失败终止不重试、ACK 状态机忽略陈旧/未知 ACK 及最大次数失败、控制鉴权/校验/查询边界。
- `CommandAckIngestorTest`（3）与 `DeviceStatusIngestorTest`（4）：坏消息丢弃、合并/归一化、队列满恢复。
- `MqttGatewayIntegrationTest`（2）：retained 在线/心跳/优雅关闭；命令在 `command-handler` 线程处理并发布 ACK；`CommandHandlerTest`（10）：单/多寄存器写、去重、永久/可重试错误分类、非法报文丢弃、TTL 过期。

#### 6.2.2 历史记录：全量测试（2026-12-17，Testcontainers 自包含，当时 48 个测试）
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

#### 6.2.3 历史记录：全量测试（2026-12-16 15:32，本地基础设施依赖）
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

#### 6.2.4 历史记录：入库质量阶段 targeted 单元测试（2026-12-16 提交前执行）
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

说明：上述 33 个测试已包含在 6.2.3 的 46 个全量结果、6.2.2 的 48 个全量结果及 6.2.1 的 94 个全量结果中；`IotPlatformApplicationTests` 的旧报告（2026-12-14 15:24:09）已被后续全量运行覆盖。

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

# 本次：交接文档更新至最新状态（仅修改 MIGRATION_HANDOFF_v1.md）
git add MIGRATION_HANDOFF_v1.md
git commit -m "更新迁移交接文档至最新状态"
git push origin main
# 结果：8dcee35..<本次文档提交短 SHA>  main -> main；纯 Markdown 提交不触发 CI
```

## 7. 当前状态：能运行什么、不能运行什么、已知报错

### 7.1 当前运行状态（2026-12-21 文档更新时核对）
- 代码仓库：分支 `main` 跟踪 `origin/main`；已推送最新代码提交 `8dcee35`；本次文档提交位于 `8dcee35` 之上。提交前工作区仅 `MIGRATION_HANDOFF_v1.md` 修改；推送后 `git status -sb` 预期干净且 `git rev-list --left-right --count origin/main...HEAD` 为 `0 0`（以实际命令复核为准）。
- Docker：Docker Desktop 已运行（Server `29.8.0`）；`my-modbus-sim` 运行中（Up 4 minutes）；`my-mysql`、`my-emqx` 已退出 2 天；`my-redis` 未运行；无关 dify `docker-*` 容器 15 个运行中（另有 `ruoyi-mysql`、`cache-demo-redis` 等已退出容器），均不要操作。
- 端口：`1502` 监听（`my-modbus-sim`）；`3306` 监听（非本项目服务）；`127.0.0.1:6379` 监听（本机 `redis-server`，本次源 PID 7004，禁止停止）；`1883/18083/3307/6380/8080/8081` 未见监听。
- 临时平台/驱动进程：无运行中的本项目临时进程；未发现 Testcontainers/Ryuk 残留容器。
- 最新测试：2026-12-20 全量 94/94（platform 60、driver 34）通过；UTC 专项 `DeviceCommandIntegrationTest` 6/6 通过；未改动本地数据库（容器化 Testcontainers 测试独立运行）。
- GitHub Actions：最新 run `50611480374`（head `8dcee35`）`success`，约 1m29s。历史失败 `50245671157`（`2c3c04b`，UTC 时区问题）已由 `54cf1af` 修复并由 `50259574756` 验证。
- 未验证事项：最新安全/状态/控制指令阶段未在本地 Compose MySQL/EMQX/Redis 上启动完整平台+驱动链路做手工 E2E；本地已有库是否已执行 `sql/03_security.sql`、`04_device_status.sql`、`05_command.sql` 未核对（`my-mysql` 当前停止）。

### 7.2 本地数据库状态（最近一次核对为 2026-12-16 停写前；2026-12-21 未重新查询）
- 当前状态（2026-12-21）：`my-mysql` 容器已退出，未查询本地库；安全/设备状态/控制指令阶段未修改本地数据库。旧库若要运行最新代码，需启动 `my-mysql` 后补执行 `sql/03_security.sql`（若尚无安全表）、`sql/04_device_status.sql`、`sql/05_command.sql`（04/05 幂等），并确认端口/密码与本地 `application.yaml`（未读取）一致。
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
- 当前代码无已知编译/运行错误（本地最新测试 94/94、CI run `50611480374` 均通过）。
- 历史 CI 失败：run `50245671157`（head `2c3c04b`）因 JVM 默认 UTC 时区下 `Timestamp.valueOf(LocalDateTime)` 与数据库 `Asia/Shanghai` 会话错位导致设备状态集成测试失败；已由 `54cf1af` 修复为显式 `value.atZone(Asia/Shanghai).toInstant()`，后续 `50259574756` 与最新 `50611480374` 均通过。
- Testcontainers 阶段失败（1.19.8 与 Docker 29 不兼容、`withInitScript` 多脚本只执行最后一个；Redis 容器未加入前的本地 Redis 依赖）均已解决，详见 9.1。
- 历史问题详见第 9 节：`curl` 中文 JSON 400、`quantity` 列不存在、死信目录不存在均为已解决/预期情况；jlibmodbus 的 `javax.comm:comm` 模型 ERROR 仍为非致命告警。
- 环境提示：Docker Desktop 必须运行，否则 Testcontainers 失败；当前 `my-mysql`/`my-emqx` 已停止，若做手工 E2E 需先经用户确认启动并补齐 SQL 脚本；本机 6379 Redis 不要停止，Compose Redis 映射 6380。

## 8. 已确认事实与关键决策

### 8.1 已确认代码事实
- 【代码事实】`DataSubscriber` 订阅 4 个主题并静态校验提取主题中的设备/采集器 ID，分别路由到 `DeviceDataService.onMessage`、`DeviceStatusIngestor.onHeartbeat/onCollectorStatus`、`CommandAckIngestor.onAck`；`@PreDestroy shutdown()` 关闭 MQTT client。
- 【代码事实】`DeviceDataServiceImpl.onMessage` 在入队前调用 `IngestMessageValidator`；拒绝只调 `IngestQualityMonitor.recordRejected` 并返回，不入队、不写 DB、不写死信；通过才计数并入队。
- 【代码事实】校验覆盖：JSON 合法性、非空 `deviceId`、主题/报文 `deviceId` 一致、设备存在且启用、点位存在且启用；缺失/空白 `pointKey` 为 `value`。
- 【代码事实】`IngestDeviceRegistry` 使用不可变 `volatile Snapshot`，读路径 `check()` 不查 DB；启动刷新、30 秒调度刷新、管理接口提交后事件刷新；快照未命中才回源 DB；TTL 5s 负缓存，最多 10,000 条，刷新或溢出清空；回源异常 fail-closed 返回 `REGISTRY_UNAVAILABLE` 且不缓存。
- 【代码事实】设备/点位增删改的实际方法发布 `DeviceConfigChangedEvent`，任务增删改不发布；`@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)` 触发刷新；禁用设备时调用 `deviceStatusService.markDisabled`；更新设备不覆盖在线状态字段。
- 【代码事实】`IngestQualityMonitor` 按原因计数；WARN 60 秒节流，输出 `suppressed`；汇总 60 秒间隔按增量输出，空闲不输出。
- 【代码事实】安全模块（`27dafad`）：`sql/03_security.sql` 新增 6 张 `sys_*` 表、29 项权限、`admin`（全权限）/`operator`（5 项：`device:view, point:view, task:view, data:view, control:execute`）；Redis 不透明 Token + 滑动 TTL + 权限缓存；`AuthFilter` 仅白名单 `POST /api/auth/login`、`GET /api/collector/config`，401/503 语义；`@RequirePerm` 403；BCrypt；`@OperateLog` + `AuditLogAsyncWriter` 异步记 `sys_operate_log`（`log_id` 唯一幂等、参数/结果截断 4000、异常截断 1000、403/登录失败不记）；`GET /api/audit/logs` 需 `log:view`；改密/禁用等执行 token 吊销与权限缓存失效。
- 【代码事实】设备在线状态（`2c3c04b` + `54cf1af`）：driver `HeartbeatPublisher` 默认每 10s 发 `device/{deviceId}/heartbeat`，`DeviceHealthTracker` 维护可达性/最后成功采集时间；`MqttGateway` 连接/重连发布 retained `ONLINE/CONNECTED`，LWT `OFFLINE/LWT`，优雅关闭 `OFFLINE/SHUTDOWN`；platform `DeviceStatusIngestor` 合并每设备最新心跳入有界队列、单线程批量 `200` 消费，`DeviceStatusServiceImpl` 用条件 SQL 更新在线/可达/离线（`HEARTBEAT_TIMEOUT/LWT/SHUTDOWN/COLLECTOR_OFFLINE/DISABLED`），`collector_status` 按 `status_time` 防陈旧覆盖，禁用立即离线、重启用需禁用后新心跳；心跳超时默认 30000ms、扫描 5000ms；`toTimestamp` 显式 `Asia/Shanghai`。
- 【代码事实】控制指令生命周期（`8dcee35`）：`POST /api/devices/{deviceId}/points/{pointKey}/control` 需 `control:execute`，校验设备/点位启用、可写、任务覆盖、值合法、发布器连接，预插 `device_command`（`SENT`、`attempt=1`、`expires_at=now+ackTimeout*maxAttempts+5000`）后发布 `device/{deviceId}/cmd`，返回 202；定时扫描（默认 1000ms、批量 100）CAS 重试或达最大次数置 `TIMEOUT/ACK_TIMEOUT`；ACK 有界队列（1000）+ 单线程消费，`SUCCESS` 终态、可重试失败保持 `SENT` 重试、不可重试/达最大次 `FAILED`，`TIMEOUT` 后迟到 ACK 覆盖结果并 `late_ack=1`、保留 `timeout_at`（`SUCCESS` 不校验 attempt，`FAILED` 要求 `event.attempt==currentAttempt`）；`GET /api/commands/{commandId}` 查询状态；默认 `ackTimeoutMs=5000/maxAttempts=3/scanIntervalMs=1000/ackQueueCapacity=1000`；driver `CommandHandler` 在单线程 `command-handler` 处理（队列 100、AbortPolicy），按 `commandId` 缓存成功与确定性永久失败（TTL 默认 120000ms、上限 4096），可重试错误不缓存，错误码 `COMMAND_EXPIRED/POINT_NOT_FOUND/POINT_READONLY/INVALID_VALUE/DEVICE_UNREACHABLE/CHANNEL_BUSY/MODBUS_IO_ERROR/MODBUS_PROTOCOL_ERROR/INTERNAL_ERROR`。
- 【代码事实】SQL 脚本共 5 个（`schema.sql`、`02_device_task.sql`、`03_security.sql`、`04_device_status.sql`、`05_command.sql`），均被平台 Testcontainers 初始化挂载；`04`/`05` 幂等。
- 【代码事实】环境与依赖：Java 21（`bc95e51`）；两个 `pom.xml` `testcontainers.version=1.21.4`；平台新增 Redis/AOP/spring-security-crypto/MyBatis-Plus 3.5.9/jsqlparser/MapStruct 1.6.3 依赖；driver 新增 Paho/Testcontainers 测试依赖。
- 【代码事实】当前仓库状态（2026-12-21 文档更新时）：
  - 分支 `main` 跟踪 `origin/main`，最新代码提交 `8dcee35`，其前为 `54cf1af`、`2c3c04b`、`27dafad`、`bc95e51`、`f6baf1d`；本地与远端同步（`0 0`），本次文档更新提交位于 `8dcee35` 之上（SHA 以 `git log -1` 为准）；
  - 全量测试最新一轮 2026-12-20：94/94 通过（iot-platform 60、modbus-driver 34），UTC 专项 6/6 通过；详见 6.2.1；
  - GitHub Actions：`f6baf1d`/`bc95e51`/`27dafad`/`54cf1af`/`8dcee35` 均 `success`，`2c3c04b` 因 UTC 时区问题 `failure` 已修复；最新 run `50611480374`（head `8dcee35`）约 1m29s；`paths-ignore: '**.md'` 使纯文档提交不触发 CI；
  - 当前 Docker：`my-modbus-sim` 运行中；`my-mysql`、`my-emqx` 已退出 2 天；未列出 `my-redis`；本地 6379 `redis-server` 运行中（禁止停止）；无关 dify 容器 15 个运行中；无 Testcontainers/Ryuk 残留；
  - 当前本地端口：`1502`、`3306`（非本项目）、`127.0.0.1:6379` 监听；`1883/18083/3307/6380/8080/8081` 未监听；
  - 本地数据库未在 2026-12-16 之后重新核对，`my-mysql` 当前停止；安全/状态/控制指令阶段未做本地完整链路 E2E，覆盖来自 Testcontainers 集成测试（安全 6、设备状态 3、控制指令 6、MQTT 驱动 2 等）。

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
- **CI 集成测试数据库初始化覆盖全部 5 个 SQL 脚本**：`AbstractIntegrationTest` 顺序挂载 `01..05`，新模块依赖的 `sys_*`、`collector_status`、`device_command` 与设备状态列在测试库中自动就绪，保证新集成测试自包含。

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

### 9.2 禁区/不要重复的动作
- 未经预览和用户明确确认，不修改文件、不提交、不推送；用户已明确批准的阶段提交（`02fc348`、`d282b79`、`726ea02`、`a003481`、`09a2153`、`fe3f0f3`、`f54bacd`、`f6baf1d`、`bc95e51`、`27dafad`、`2c3c04b`、`54cf1af`、`8dcee35`）及本次交接文档更新（用户原话“确认更新吧，更新完成后，提交并推送”）已完成/已授权；后续新改动（含再改交接文档内容）仍遵循先预览再确认。
- 不提交/不暂存：`.env`、`iot-platform/.../application.yaml`、`modbus-driver/.../application.yaml`、`data/dead-letter/`、`iot-code.jpg`；不覆盖已有本地 `application.yaml`；不把 `.example.yaml` 改成自动加载名；不把 `application-test.yaml` 误当作本地配置。
- 不删除 MySQL 数据卷/命名卷、不执行 `docker compose down -v`、不清空 `device_data` 历史数据、不删除 `sys_*`/`collector_status`/`device_command` 数据；数据库测试数据清理前需确认范围并记录。
- 不操作无关 Docker 容器（dify `docker-*`、`ruoyi-mysql`、`cache-demo-redis` 等）；不停止本机 6379 `redis-server`；不手工删除 Ryuk 管理的随机测试容器（等待约 10 秒自动清理）。
- 不在 Docker Desktop 未运行时反复重跑测试或误判为代码失败；本地 E2E 启动/停止项目容器前需与用户确认，停止 Windows Java 进程必须用真实 PID `taskkill //F //PID`，不用 MSYS `kill`。
- 不把 Testcontainers 测试说成“完整业务集成测试”：当前集成测试已覆盖安全/RBAC/审计、设备在线状态、控制指令生命周期与驱动 MQTT 命令 ACK；仍缺少入库故障回退/死信写入恢复、`REGISTRY_UNAVAILABLE`、负缓存过期刷新等业务集成测试，不能宣称这些已集成验证。
- 不把 `REGISTRY_UNAVAILABLE` 说成已经过 E2E 或集成测试实测（目前仅 `IngestDeviceRegistryTest` 单元测试证据）；不把历史 E2E 结论套用到新增安全/状态/指令阶段。
- 不在未加载/未执行最新 SQL 脚本的本地库上声称新功能 E2E 通过；不假设本地库已有 `sys_*`、`collector_status`、`device_command`。
- 不把 UTC 时区问题当作已翻篇：新增时间相关 SQL 必须显式 `Asia/Shanghai`；提交前建议做 `-Duser.timezone=UTC` 专项测试。
- 不把 `SENT` 下 `SUCCESS` ACK 改成强校验 attempt（当前实现与测试约定见 9.1 第 22 条）；不在未同步测试的情况下改 ACK 状态机。
- 不引用已过时结论：当前测试数 94（平台 60、驱动 34），不是 48/46；当前 Java 21，不是 17；当前 CI `paths-ignore '**.md'`，不是“文档提交也触发”。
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
5. **已完成：测试与文档**
   - 2026-12-20 全量 94/94 通过、UTC 专项 6/6 通过；README 已同步最新能力/接口/配置/限制/路线图；本次交接文档更新已获用户授权提交推送。
6. **待确认（非代码缺陷）：本地旧库与手工 E2E**
   - 本地 `my-mysql`/`my-emqx` 当前停止，旧库未验证已执行 `03/04/05` 脚本；最新阶段未在本地 Compose 全链路做手工 E2E（仅 Testcontainers 集成测试覆盖）。如需手工验证，需用户确认启动容器与执行脚本。

### P1：下一阶段功能（等待用户选择，不得自行开工）
- 候选项（来自 README 路线图未勾选部分与历史讨论，按推荐顺序供用户选择）：
  1. **实时看板与阈值告警**：WebSocket 推送 + ECharts 实时展示 + 阈值告警（含历史讨论的“30 秒配置刷新控制空窗”处理）；
  2. **死信重放与管理**：死信查询/重放/清理接口及页面；
  3. **OpenAPI/接口文档**：如需要，OpenAPI 3 文档（是否需要 JWT 替代/兼容当前 Redis Token 由用户决定）；
  4. **完整业务集成测试补齐**：入库连接回退/指数退避、记录级重试与死信写入恢复、`REGISTRY_UNAVAILABLE`、负缓存 TTL/刷新、旧功能端到端回归；
  5. **其他**：多驱动实例横向扩展（较后）、审计日志归档清理、前端管理页面等。
- 用户尚未确认下一项；不得自行开工。

### P2：质量与工程化
- 保持 CI 绿：push/PR 到 `main`（代码/配置变更）自动运行两模块矩阵；`paths-ignore: '**.md'` 下文档提交不触发，新增代码提交后核对 Actions 结果。
- 在 Testcontainers 基础上补足未覆盖业务集成测试（入库回退/死信/注册表异常/负缓存）；当前集成测试覆盖范围为安全、设备状态、控制指令、驱动 MQTT。
- 本地旧库升级与全链路验证：启动 `my-mysql`/`my-emqx`/`my-redis` 前先确认；按顺序执行 5 个 SQL；必要时重新打包 jar 并记录测试数据清理。
- 保持 README 与最新行为/接口/配置/限制/路线图同步；新增模块及时补示例配置与测试配置。
- 检查并处理历史数据是否保留（先问用户，不能擅自删）；审计日志归档/清理策略待用户确定。
- 交接文档已纳入 Git 管理；维护节奏（每阶段更新 vs 多轮后集中生成）待用户决定。

## 11. 开放问题/需要用户确认

1. **下一阶段做哪一项？** 安全、设备在线状态、控制指令生命周期已完成；候选项见 P1（实时看板 WebSocket+告警、死信重放管理、OpenAPI、补齐业务集成测试等），需用户选择并预览方案后再开工。
2. **是否在当前令牌体系上引入 JWT/OpenAPI？** 当前是 Redis 不透明 Token（可即时吊销）；如果下一阶段需要 OpenAPI/JWT，需确认是文档化现有 Bearer 令牌还是替换令牌方案。
3. **30 秒配置刷新控制空窗与实时看板**：此前用户提出“等封装 websocket 的时候来做”，是否与阈值告警一起作为下一阶段 WebSocket 范围，尚未最终确认。
4. **审计日志归档清理**：用户曾询问“审计日志审核的边界在哪里，什么阶段来加归档清理”；当前只做到异步写入/分页查询与截断，归档清理策略与触发条件待定。
5. **本地运行与手工 E2E**：`my-mysql`、`my-emqx` 已停止、本地库未验证新脚本；新会话是否启动完整链路做手工 E2E（含 `03/04/05`、重新打包、控制指令/安全/状态接口验证），需要用户确认。
6. **历史数据保留策略**：本地旧库仍保留历史 `sim-01/humidity`、`sim-02/temperature` 与 `sim-01/value` 行（最近核对为 2026-12-16，当前容器停止）；是否清理成演示基线需用户决定。
7. **全量测试/CI 是否作为提交前硬性要求**：目前各阶段均全量跑通并等 CI 绿，但尚未形成固定规则；Testcontainers 需要 Docker Desktop 运行。
8. **交接文档维护节奏（讨论中）**：是每轮/每阶段更新，还是多轮后集中生成；当前实际做法是用户明确要求“更新迁移交接文档并提交推送”。
9. **无关 Docker 容器**：dify `docker-*` 15 个运行中及 `ruoyi-mysql`/`cache-demo-redis` 等属于其他项目；不要触碰。

## 12. 不确定或可能因压缩丢失的信息

### 12.1 摘要与实际代码逐项核对（2026-12-21 文档更新时，只读命令核对）
| 摘要/条目 | 实际代码/仓库核对结果 | 结论 |
|---|---|---|
| 最新提交 `8dcee35` 控制指令生命周期，33 files +2451/-148 | `git log`/`git show --stat` 一致；提交时间 2026-12-20 18:08:21 +0800 | 一致 |
| 前序提交 `54cf1af`（1 file）、`2c3c04b`（38 files）、`27dafad`（68 files）、`bc95e51`（4 files）、`f6baf1d`（1 file） | `git log` 与 `git show --stat` 记录一致 | 一致 |
| 工作区/同步状态 | 修改前 `git status -sb` 为 `## main...origin/main`、`git rev-list --left-right --count origin/main...HEAD` 为 `0 0`；仅 `MIGRATION_HANDOFF_v1.md` 将被本次文档更新修改 | 一致（推送后需复核） |
| 全量 94/94（platform 60、driver 34），UTC 专项 6/6 | 测试类与数量来自 `target/surefire-reports` 与全量运行结果；UTC 命令 `-Dtest=DeviceCommandIntegrationTest -DargLine="-Duser.timezone=UTC"` 6/6；详见 6.2.1 | 已执行验证 |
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

核对结论：**安全模块（`27dafad`）、设备在线状态（`2c3c04b` + `54cf1af`）、控制指令生命周期（`8dcee35`）的源码结构、SQL 脚本、测试类/数量、示例与测试配置、CI 运行结果均与交接摘要一致。历史入库质量/Testcontainers/CI 阶段的事实已在 4.2–4.5、6.2.2–6.2.4、7.3 保留。明确未验证项：本地旧库脚本应用与最新阶段本地手工 E2E；不得将集成测试结果表述为本地 Compose 全链路 E2E。**

### 12.2 不确定或丢失信息
- **上下文压缩次数/早期对话原话**：仅可见摘要，无法量化压缩次数；部分早期用户原话仅保留摘要，不能逐字恢复【缺失】。
- **历史 E2E 原始日志/helper**：`/tmp/MqttPublish.java`、`/tmp/iot-quality-*.log`、旧测试日志（`/tmp/ci-*.log`、`/tmp/tc-*.log` 等）为临时文件，可能已清理/重启后不存在；历史 E2E 细节依据当时记录与最终状态【原始文件可能缺失】；2026-12-20 最新全量测试日志路径未在交接中固化，仅保存了测试计数与结论。
- **本地配置/凭据**：未读取本地 `.env` 与两个 `application.yaml`，实际 MySQL 密码、Redis 端口覆盖、MQTT 配置可能与示例不同【不确定】；本次文档未改动它们。
- **本地数据库现状**：2026-12-16 之后未查询；`my-mysql` 2026-12-21 核对时已退出。旧库是否已执行 `03/04/05`、是否保留历史数据计数、卷名是否仍为 `iot-project_mysql-data` 均未复核【不确定】。
- **最新阶段本地手工 E2E**：安全/设备状态/控制指令仅由 Testcontainers 集成测试与单元测试验证；未在本地 Compose MySQL/EMQX/Redis 上启动最新 jar 做手工联调，未重新打包 jar；旧 jar 为 2026-12-15/16 产物【未验证项】。
- **Docker/端口为时间点快照**：2026-12-21 核对的容器状态、相对运行时长、PID（如本机 Redis 7004、1502 的 PID 35984、3306 的 PID 9576）随后可能变化；新会话需重新只读核对【快照】。
- **GitHub Actions 耗时**：run 时间与 job 耗时来自 `gh run list` 的时间戳约数（如 37s/1m22s），依赖 runner 负载；runner 预装 Maven 版本未固定、actions 版本未固定 commit SHA【近似/不确定具体版本】。
- **本次文档提交 SHA**：更新时尚未执行 commit，文档内以 `<本次文档提交>` 占位；提交后以 `git log -1` 为准。
- **部分细节来自源码 grep/抽查**：安全模块各管理接口对 token 吊销/缓存失效的覆盖、审计注解逐方法覆盖，以及旧模块内部某些错误文案，未逐行重读全部实现；本交接以已核对的关键路径与测试行为为准【可能存在未列细节】。

## 13. 新会话开场建议（下一步先做什么）

1. **先读本交接文档 + 只读检查**：
   ```bash
   cd "/c/Users/29307/Desktop/iot-project"
   git status --short --branch
   git log -8 --oneline
   ```
   预期 `HEAD` 为本次交接文档提交（`更新迁移交接文档至最新状态`），其下依次为 `8dcee35`（控制指令生命周期）、`54cf1af`（时区修复）、`2c3c04b`（设备在线状态）、`27dafad`（安全模块）、`bc95e51`（Java 21）、`f6baf1d`（CI 忽略 Markdown）、`7901821`/`3f3c84f`/`f057032` 等历史提交；`main...origin/main` 同步且工作区干净。
2. 最新代码与文档均已提交推送，不需要重复提交或重复推送。纯文档提交不会触发新 CI；最近一次 CI 为 `8dcee35` 的 run `50611480374` success。若继续改代码/配置，推送后通过 `gh run list`/`gh run watch` 查看新 run。
3. 下一阶段需等用户选择并确认方案后再动手：候选项为实时看板 WebSocket+ECharts+阈值告警、死信重放与管理、OpenAPI/JWT（需确认与现有 Redis Token 的关系）、补齐入库/死信等业务集成测试；先预览改动范围与计划。
4. 测试现状与重跑方式：
   - Testcontainers 自包含测试需要 **Docker Desktop 运行**：
     ```bash
     cd "/c/Users/29307/Desktop/iot-project/iot-platform" && mvn -B -ntp test
     cd "/c/Users/29307/Desktop/iot-project/modbus-driver" && mvn -B -ntp test
     ```
   - 预期合计 94 个测试（平台 60、驱动 34）；不需要本地 MySQL/EMQX/Redis，也不依赖 8080；时间相关改动建议追加 `-Dtest=DeviceCommandIntegrationTest -DargLine="-Duser.timezone=UTC"` 专项；
   - 纯单元测试可 `-Dtest=...` 指定；Maven 退出后随机命名 emqx/redis/ryuk 容器等待约 10 秒由 Ryuk 清理，不要手工删除。
5. 若要本地启动完整链路或做手工 E2E：先征得用户同意并确认 Docker Desktop 已运行；`my-mysql`、`my-emqx` 当前已退出，需在确认后启动并执行缺失的 `sql/03_security.sql`、`04_device_status.sql`、`05_command.sql`；不要操作本机 3306 其他 MySQL 与 6379 本地 Redis；本地配置端口/密码可能与示例不同（`application.yaml` 未读取）；旧 jar 需重新打包才包含新功能。
6. 保持所有约束：先预览再改、敏感文件不提交、禁止 `docker compose down -v` / 删除数据卷 / 清空历史数据、不操作无关容器、不停止本机 6379 Redis、Windows Java 进程用真实 PID `taskkill //F //PID`、Git Bash 不直接 `curl -d` 中文 JSON、不把 202 说成设备执行成功、不把集成测试说成本地全链路 E2E、不宣称文档提交产生 CI、测试/验证后清理临时数据与临时进程。

---

## 精简版交接包（≤800字）

项目 `C:\Users\29307\Desktop\iot-project`（`https://github.com/changmenhaihu/IOT_lhy`，`main`），Java 21 / Spring Boot 3.3.5，模块 `iot-platform`、`modbus-driver`，5 个 SQL 脚本。最新代码提交 `8dcee35`（控制指令生命周期），其前 `54cf1af`（时区修复）、`2c3c04b`（设备在线状态）、`27dafad`（安全/RBAC/审计）、`bc95e51`（Java 21）、`f6baf1d`（CI 忽略 `.md`）；两次文档更新位于其上（SHA 见 `git log -1`），已同步 `origin/main`。

已实现：Redis Token 鉴权/RBAC/审计；驱动心跳/LWT/retained 状态与平台在线离线；控制指令 202 下发、超时重试、ACK 状态机、迟到 ACK、状态查询及驱动去重缓存。测试 94/94（平台 60、驱动 34），UTC 专项 6/6；CI 最新 run `50611480374`（`8dcee35`）成功，`2c3c04b` 历史失败已修复。

环境：Docker 已运行；`my-modbus-sim` 运行中，`my-mysql`/`my-emqx` 已退出，本机 6379 Redis 运行中（勿停），dify 容器勿动；无 Ryuk 残留。本地旧库未确认已应用 `03/04/05` 脚本，最新阶段未做本地手工 E2E。

约束：改文件/提交先预览确认（本次文档更新已授权提交推送）；不提交 `.env`、本地 `application.yaml`、死信、`iot-code.jpg`；不删卷、不 `down -v`、不清历史数据；不动无关容器；停 Java 用真实 PID `taskkill //F //PID`；时间参数显式 `Asia/Shanghai`；不虚报 CI/E2E；纯文档提交不触发 CI。

下一步：只读检查仓库；等用户选下一阶段（实时看板 WebSocket+告警、死信重放、OpenAPI、补齐业务集成测试等）并先预览再实现；本地 E2E 需用户确认启动容器并补 SQL。
