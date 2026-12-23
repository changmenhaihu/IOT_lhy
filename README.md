# 工业物联网数据采集与控制平台（IOT_lhy）

[![CI](https://github.com/changmenhaihu/IOT_lhy/actions/workflows/ci.yml/badge.svg)](https://github.com/changmenhaihu/IOT_lhy/actions/workflows/ci.yml)

一个基于 Spring Boot 3 的轻量级工业物联网实践项目，打通 **Modbus 设备采集 → MQTT 消息传输 → 批量入库 → 历史查询 → 远程控制** 的完整链路，并附带 Docker Compose 基础设施与 Modbus 从站模拟器，可直接在本地复现。

## 系统架构

```mermaid
flowchart LR
    SIM["Modbus 从站模拟器<br/>oitc/modbus-server · 1502"]
    DRV["modbus-driver<br/>配置轮询 / 多任务采集 / 指令执行"]
    MQ[("EMQX<br/>MQTT Broker · 1883")]
    PLAT["iot-platform<br/>数据订阅 / 批量入库 / 管理 API"]
    DB[("MySQL 8.0<br/>iot_platform · 3307")]
    REDIS[("Redis 7<br/>Token / 权限缓存 · 6380")]
    CLIENT["HTTP 客户端"]

    SIM <-- "Modbus TCP<br/>保持寄存器读写" --> DRV
    DRV -. "每 30s 拉取 /api/collector/config" .-> PLAT
    DRV -- "发布 device/{deviceId}/data、heartbeat 与 device/{deviceId}/cmd/ack" --> MQ
    DRV -- "发布 retained collector/{collectorId}/status（含遗嘱）" --> MQ
    MQ -- "订阅 device/+/data、device/+/heartbeat、collector/+/status、device/+/cmd/ack" --> PLAT
    PLAT -- "发布 device/{deviceId}/cmd" --> MQ
    MQ -- "订阅 device/+/cmd" --> DRV
    PLAT -- "批量写入 / 配置快照 / 设备状态 / 指令生命周期 / RBAC / 审计日志" --> DB
    PLAT -- "Token 会话 / 权限缓存" --> REDIS
    CLIENT -- "登录获取 Token<br/>设备 / 点位 / 任务管理<br/>历史数据 / 控制指令" --> PLAT
```

### 数据流

1. **配置管理**：通过管理 API 维护设备、点位与采集任务，平台提供配置快照 `/api/collector/config`；
2. **采集**：`modbus-driver` 每 30 秒拉取一次快照，为每个采集任务独立调度，通过 Modbus TCP 读取任务范围，再按点位定义完成数据类型、字节序与缩放换算，发布到 `device/{deviceId}/data`（报文含 `deviceId`、`pointKey`、`value`）；
3. **在线状态**：`modbus-driver` 每 10 秒向 `device/{deviceId}/heartbeat` 发布心跳（含 `collectorId`、`modbusReachable`、`lastCollectSuccessAt`），并在 `collector/{collectorId}/status` 发布 retained 的采集器状态（连接与重连为 `ONLINE/CONNECTED`，MQTT 遗嘱为 `OFFLINE/LWT`，优雅停机为 `OFFLINE/SHUTDOWN`）；`iot-platform` 订阅 `device/+/heartbeat` 与 `collector/+/status`，心跳入有界队列按设备合并最新后由单线程批量条件更新 `device` 状态，采集器离线时批量下线其设备，心跳超时扫描将失联设备标记离线；
4. **入库**：`iot-platform` 订阅通配主题 `device/+/data`，校验报文与主题设备号一致、设备与点位存在且启用后放入内存队列，定时任务每 500ms 批量写入 MySQL（单批最多 100 条）；
5. **查询**：客户端通过 REST API 按设备、点位与时间范围查询历史数据；
6. **控制**：客户端调用点位控制接口，平台校验设备、点位启用且 `writable=true`、点位被启用任务覆盖及控制值合法后，生成 `commandId` 并落库 `device_command`（状态 `SENT`），向 `device/{deviceId}/cmd` 发布带 `commandId`、`attempt`、`issuedAt`、`expiresAt` 的指令并立即返回 `202 Accepted`；`modbus-driver` 在单线程 `command-handler` 中校验过期时间、定位点位，完成数据类型、字节序与缩放反向换算后写入寄存器（16 位写单寄存器，32 位写连续寄存器），随后向 `device/{deviceId}/cmd/ack` 发布 `SUCCESS/FAILED` 回执；平台订阅 `device/+/cmd/ack`，经有界队列异步按状态机更新指令状态，并定时扫描超时未回执的 `SENT` 指令：未达最大尝试次数则递增 `attempt` 重发，达到后标记 `TIMEOUT`，超时后到达的迟到 ACK 会把状态覆盖为实际 `SUCCESS/FAILED` 并标记 `lateAck=true`、保留 `timeoutAt`；客户端可通过 `GET /api/commands/{commandId}` 查询执行状态。
7. **安全与审计**：除登录接口与驱动拉取的配置快照外，请求需先在 `Authorization: Bearer <token>` 中携带登录 Token；平台基于 Redis 校验会话、按 `@RequirePerm` 注解校验权限，并对关键写操作异步记录操作审计日志（操作人、模块、动作、参数、结果、耗时与失败原因）。

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 边缘驱动 | Java 21、Spring Boot 3.3.5、jlibmodbus 1.2.9.7、Eclipse Paho MQTT 1.2.5 |
| 平台后端 | Java 21、Spring Boot 3.3.5、Spring Web、Spring AOP、Spring Data Redis、MyBatis-Plus 3.5.9、MapStruct 1.6.3 |
| 认证与密码 | Redis 不透明 Token 会话 + 注解鉴权（`@RequirePerm`）、Spring Security Crypto（BCrypt） |
| 消息中间件 | EMQX（MQTT Broker，QoS 1） |
| 存储 | MySQL 8.0、Redis 7（Token 会话、用户权限缓存） |
| 基础设施 | Docker Compose、Modbus 从站模拟器（oitc/modbus-server）、Testcontainers |

## 功能特性

- Modbus TCP 保持寄存器采集与写入
- 多设备、多点位、多采集任务管理：设备 / 点位 / 任务 REST API，参数校验与级联删除
- 多设备 / 多点位控制：按 `deviceId + pointKey` 路由，校验 `writable`，支持 `UINT16 / INT16 / UINT32 / INT32 / FLOAT32`
- 控制指令生命周期：`POST .../control` 返回 `202 Accepted` 与 `commandId/status/attempt`；指令落库 `device_command`，无 ACK 时按 `ack-timeout-ms` 与 `max-attempts` 自动重试，全部超时标记 `TIMEOUT`（`ACK_TIMEOUT`）；超时后到达的迟到 ACK 将状态覆盖为实际 `SUCCESS/FAILED` 并标记 `lateAck=true`、保留 `timeoutAt`；`GET /api/commands/{commandId}` 查询执行状态、`GET /api/commands` 分页列表（可按设备/状态过滤）、`POST /api/commands/{commandId}/cancel` 取消（仅 `SENT`）、`POST /api/commands/{commandId}/retry` 人工重试（新建指令）
- 指令 ACK 入队：平台订阅 `device/+/cmd/ack`，校验主题与报文 `deviceId` 一致及字段合法性后放入有界队列（默认 1000），由单线程消费者条件更新指令状态，队列满时丢弃并节流告警；心跳队列与 ACK 队列相互独立、各自单线程消费，二者队列满丢弃均累计计数（`@TempDir` 无关的 `getDroppedAckCount/getDroppedSignalCount` 供监控诊断）
- 设备离线策略：`iot.command.offline-policy` 支持 `lenient`（默认，不做 fail-fast，等 ACK 超时）与 `strict`（下发时设备离线直接 `409` 快速拒绝）；`strict` 模式仅以设备 `online` 状态判定，心跳上线后恢复下发
- 设备状态变更历史：`device_status_history` 记录 `online` 每次翻转（上线/离线）的时刻、可达状态、离线原因与采集器 ID，仅状态真正变化时落一条；`GET /api/devices/{deviceId}/status/history` 分页查询
- 驱动执行可靠性与幂等：指令在单线程有界队列（`command-handler`，容量 100）执行，ACK 区分永久失败与可重试失败（`errorCode/retryable`）；成功及确定性永久失败（过期、点位不存在、只读、值非法）结果按 `commandId` 短时缓存（默认 120s），MQTT 重投不重复判定/写寄存器；无 `commandId` 的旧格式指令直接丢弃并告警
- 配置热更新：驱动每 30s 拉取配置快照，自动新增、取消采集任务
- 数据订阅通配主题 `device/+/data`，报文携带 `pointKey`，支持多测点入库
- MQTT QoS 1 消息上报与指令下发，`cleanSession=false` 保留会话订阅
- 设备在线 / 离线检测：驱动定时上报心跳与采集健康状态（`modbusReachable`、`lastCollectSuccessAt`），平台有界队列按设备合并最新心跳后批量条件更新状态，心跳超时自动标记 `HEARTBEAT_TIMEOUT`
- 采集器状态：retained `collector/{collectorId}/status` + MQTT 遗嘱 `OFFLINE/LWT` + 优雅停机 `OFFLINE/SHUTDOWN`，按状态时间戳丢弃迟到的旧状态，采集器离线时批量下线其设备
- 设备状态边界保护：禁用/删除/未知设备的心跳被安全忽略，禁用立即离线并记录 `DISABLED`，重新启用后新心跳可恢复在线
- 内存队列削峰 + 定时批量入库（500ms / 100 条）
- 统一错误响应：管理接口通过全局异常处理返回 `400 / 401 / 403 / 404 / 409 / 500 / 503` 与 `ApiError` 结构
- 认证与会话：`POST /api/auth/login` 签发 Redis 不透明 Token（滑动过期，默认 7200s），支持登出、修改密码与当前用户信息查询；`/api/collector/config` 与登录接口为白名单
- RBAC 权限控制：用户 / 角色 / 权限管理与绑定关系维护，BCrypt 密码存储，`@RequirePerm` 注解 + 拦截器校验权限；用户权限缓存 1800s，角色、权限或用户变更后主动失效
- 操作审计：`@OperateLog` AOP 采集操作人、模块、动作、请求参数、响应结果、耗时与异常信息，经有界异步线程池写入 `sys_operate_log`（失败操作同样记录），支持分页筛选查询
- 入库失败降级：连接类故障指数退避重试，数据类故障逐条隔离，单条重试 3 次仍失败写入死信表
- 有界队列：默认容量 10000，溢出时最旧数据转入死信，避免内存无限增长
- 死信重放与管理：死信落 MySQL `device_data_dead_letter`（写表失败降级 JSONL），提供分页检索、单条/批量人工重放与人工放弃；重放走独立通道直接幂等入库，失败只原地累加 `replayCount`，达上限熔断为 `ABANDONED`，不产生新死信、不回内存队列
- 入库质量检查：校验主题与报文 `deviceId` 一致、设备与点位存在且启用、`value` 非空且为有限数，未知/禁用设备点位或数值非法的数据在入队前丢弃并计数，不进入死信
- 入库幂等去重：驱动采集时打点 `eventTime`（ISO-8601 UTC，一次采集批次共享同一时间），`device_data` 以 `(device_id, point_key, event_time)` 唯一索引 + `INSERT ... ON DUPLICATE KEY UPDATE` 保证 MQTT QoS1 重投/失败回队重试只落一条；缺 `eventTime` 的旧报文回退到接收时间（不拒收）；存量 NULL 由 `sql/07_dedup_event_time.sql` 按 id 派生唯一值回填后再加唯一索引
- 历史数据查询：按设备、时间范围过滤，条数上限 500
- 实时看板 WebSocket 推送：`/ws/dashboard` 下发 `data`（入库成功的实时数据点）、`device_status`（`online` 翻转）、`command_status`（指令受理/ACK/超时/取消/重试）三类消息；默认全量订阅，可按 `deviceIds` 与 `types` 收窄；复用既有权限裁剪可订阅主题，支持 query token 与首帧 auth 两种鉴权，推送线程池与业务线程隔离、慢客户端超限自动断开
- 半双工通道保护：`ReentrantLock` 保证采集与写入串行执行

## 项目结构

```text
iot-project/
├── docker-compose.yaml              # EMQX / MySQL / Redis / Modbus 模拟器
├── .env.example                     # 环境变量示例（复制为 .env 使用）
├── sql/
│   ├── schema.sql                   # 建库与 device_data 表
│   ├── 02_device_task.sql           # 设备 / 点位 / 采集任务表与 sim-01 示例数据
│   ├── 03_security.sql              # 用户 / 角色 / 权限 / 关联表 / 操作审计表与初始数据
│   ├── 04_device_status.sql         # device 在线/采集健康/离线字段与索引、collector_status 表（幂等）
│   ├── 05_command.sql               # device_command 控制指令生命周期表（幂等）
│   ├── 06_contract.sql              # command:query 权限补授（幂等）
│   ├── 07_dedup_event_time.sql      # device_data 加 event_time、回填存量、加幂等唯一索引（幂等）
│   ├── 08_device_status_history.sql # device_status_history 设备在线状态变更历史表（幂等）
│   └── 09_dead_letter.sql           # device_data_dead_letter 死信表 + 死信管理权限（幂等）
├── iot-platform/                    # 平台后端（Spring Boot Web）
│   ├── src/main/java/org/lhy/iotplatform/
│   │   ├── DataSubscriber.java              # MQTT 订阅入口：data / heartbeat / collector status / cmd ack
│   │   ├── command/                         # CommandPublisher（指令发布端）、CommandAckIngestor（ACK 校验与有界队列异步消费）
│   │   ├── status/                          # DeviceStatusIngestor：状态校验、按设备合并、单线程异步消费
│   │   ├── ingest/                          # 入库质量：设备点位注册表、报文校验、拒绝统计
│   │   ├── ws/                              # 实时看板 WebSocket：握手鉴权、会话注册表、订阅过滤、推送服务与事件桥接
│   │   ├── event/                           # 领域事件：配置变更、实时数据、设备状态翻转、指令状态变更
│   │   ├── security/                        # AuthFilter / PermissionInterceptor / TokenService / SecurityConfig
│   │   ├── audit/                           # @OperateLog 切面、异步写入器、审计模块枚举与 DTO
│   │   ├── annotation/                      # @RequirePerm / @OperateLog
│   │   ├── convert/                         # MapStruct：审计日志与用户响应转换
│   │   ├── controller/
│   │   │   ├── AuthController.java          # 登录 / 登出 / 当前用户 / 修改密码
│   │   │   ├── UserAdminController.java     # 用户管理
│   │   │   ├── RoleController.java          # 角色管理
│   │   │   ├── PermissionController.java    # 权限管理
│   │   │   ├── AuditLogController.java      # 操作审计查询
│   │   │   ├── DeviceController.java        # 设备管理
│   │   │   ├── DevicePointController.java   # 点位管理
│   │   │   ├── CollectionTaskController.java# 采集任务管理
│   │   │   ├── CollectorConfigController.java # 配置快照（白名单）
│   │   │   ├── DeviceDataController.java    # 历史数据查询
│   │   │   ├── ControlController.java       # 控制指令下发（202 受理）
│   │   │   └── CommandController.java       # 控制指令执行状态查询
│   │   ├── service/
│   │   │   ├── DeviceManagementService.java
│   │   │   ├── DeviceStatusService.java              # 心跳/采集器状态/禁用/超时下线条件更新
│   │   │   ├── DeviceCommandService.java             # 指令下发、ACK 状态机、重试/超时扫描与状态查询
│   │   │   ├── CollectorConfigService.java           # 配置快照组装
│   │   │   ├── AuthService.java / RbacAdminService.java / AuditLogService.java
│   │   │   └── impl/
│   │   │       ├── DeviceManagementServiceImpl.java  # 管理业务与校验
│   │   │       ├── DeviceStatusServiceImpl.java      # 状态条件 SQL 更新与超时扫描
│   │   │       ├── DeviceCommandServiceImpl.java     # 指令落库、条件 SQL CAS 状态机、重试抢占与超时标记
│   │   │       ├── CollectorConfigServiceImpl.java
│   │   │       ├── DeviceDataServiceImpl.java        # 队列缓冲 + 批量入库
│   │   │       ├── AuthServiceImpl.java / RbacAdminServiceImpl.java / AuditLogServiceImpl.java
│   │   ├── config/                          # MQTT / 设备状态 / 指令生命周期 / 入库 / 安全 / 审计配置与 MyBatis-Plus 分页插件
│   │   ├── exception/
│   │   │   ├── ApiException.java            # 业务异常
│   │   │   └── GlobalExceptionHandler.java  # 统一错误响应
│   │   ├── dto/
│   │   │   ├── ApiError.java
│   │   │   ├── control/                     # 控制请求 / 响应 DTO
│   │   │   ├── command/                     # 指令下发 / ACK 消息、ACK 事件与状态响应 DTO
│   │   │   ├── management/                  # 管理接口请求 DTO
│   │   │   ├── status/                      # HeartbeatMessage / CollectorStatusMessage / 更新与事件 DTO
│   │   │   ├── dashboard/                   # 看板推送体：实时数据点与设备状态翻转
│   │   │   └── security/                    # 登录 / 用户 / 角色 / 权限 / 审计 DTO
│   │   ├── entity/                          # Device / DevicePoint / CollectionTask / DeviceData / CollectorStatus / DeviceCommand / Sys*
│   │   └── mapper/                          # MyBatis-Plus Mapper（Device* / CollectorStatus / DeviceCommand / Sys*）
│   └── src/main/resources/
│       ├── application.example.yaml # 配置示例
│       └── application.yaml         # 本地配置（git 忽略）
└── modbus-driver/                   # 边缘采集驱动（Spring Boot）
    ├── src/main/resources/
    │   ├── application.example.yaml # 配置示例
    │   └── application.yaml         # 本地配置（git 忽略）
    └── src/main/java/org/lhy/modbusdriver/
        ├── collector/               # 配置加载、任务调度、设备连接、健康跟踪、心跳、采集器状态、MQTT 网关、指令执行与幂等缓存
        ├── dto/command/             # 指令下发报文与 ACK DTO
        └── ModbusTest.java          # 手动读取寄存器的调试入口
```

## 快速开始

### 环境要求

- JDK 21+
- Maven 3.9+
- Docker 与 Docker Compose

### 1. 启动基础设施

复制环境变量示例，并按需修改数据库密码：

```bash
cp .env.example .env
```

`.env` 中的 `MYSQL_ROOT_PASSWORD` 会被 Docker Compose 用于初始化 MySQL。

启动 EMQX、MySQL、Redis 与 Modbus 模拟器：

```bash
docker compose up -d
```

| 服务 | 容器名 | 本机端口 | 说明 |
| --- | --- | --- | --- |
| EMQX | `my-emqx` | 1883 / 18083 | MQTT 服务 / 管理控制台 |
| MySQL | `my-mysql` | 3307 | 数据库（映射自容器 3306） |
| Redis | `my-redis` | 6380 | Token 会话与权限缓存（映射自容器 6379，避开本机已占用的 6379） |
| Modbus 模拟器 | `my-modbus-sim` | 1502 | Modbus TCP 从站（映射自容器 5020） |

MySQL 数据保存在 Compose 命名卷 `iot-project_mysql-data` 中，`docker compose down` 不会删除数据；如需连同数据一起清理，使用 `docker compose down -v`。

EMQX 管理控制台地址为 <http://localhost:18083>，默认账号 `admin` / `public`。

### 2. 初始化数据库

初始化脚本位于 `sql/` 目录，均使用 `CREATE DATABASE/TABLE IF NOT EXISTS` 与 `INSERT IGNORE`，可重复执行，不会影响已有数据：

- `sql/schema.sql`：建库与 `device_data` 表；
- `sql/02_device_task.sql`：设备、点位、采集任务表与 `sim-01` 示例数据；
- `sql/03_security.sql`：`sys_user`、`sys_role`、`sys_permission`、`sys_user_role`、`sys_role_permission`、`sys_operate_log` 表，以及内置角色 `admin`（全部 29 项权限）、`operator`（`device:view`、`point:view`、`task:view`、`data:view`、`control:execute`）与初始管理员账号 `admin` / `admin123`；`sql/06_contract.sql` 在其上新增第 30 项权限 `command:query` 并补授 admin/operator（幂等，可重复执行）；
- `sql/04_device_status.sql`：为 `device` 表幂等新增 `online`、`reachable`、`last_heartbeat_at`、`last_collect_success_at`、`offline_at`、`offline_reason`、`collector_id` 字段与 `idx_device_online_heartbeat`、`idx_device_collector_online` 索引，并创建 `collector_status` 表；
- `sql/05_command.sql`：创建 `device_command` 控制指令生命周期表（`command_id` 唯一、状态、尝试次数、重试/过期时间、迟到 ACK 标记、错误信息等）及 `idx_device_command_retry`、`idx_device_command_device_created` 索引。
- `sql/07_dedup_event_time.sql`：为 `device_data` 幂等新增 `event_time DATETIME(3) NOT NULL`（采集事件时间），将存量 `NULL` 按主键 `id` 派生唯一值回填（避免相同默认值导致唯一索引冲突），再加唯一索引 `uk_device_point_event (device_id, point_key, event_time)`；已有旧库在启动新版平台/驱动前必须执行此脚本。
- `sql/08_device_status_history.sql`：创建 `device_status_history` 表（设备 `online` 状态翻转历史：变更后状态、可达状态、离线原因、采集器 ID、变更时刻）及 `idx_device_status_history_device_time` 索引，幂等可重复执行。
- `sql/09_dead_letter.sql`：创建 `device_data_dead_letter` 死信表（唯一键 `uk_dead_letter_device_point_event` 与 `device_data` 幂等键一致，含 `status`、`attempts`、`replay_count`、`last_error` 等重放治理字段）与 `idx_dead_letter_status_created`、`idx_dead_letter_device` 索引，并新增 `deadletter:view`、`deadletter:replay` 权限（admin 自动获得）；死信重放与管理接口依赖此脚本。

```bash
# Git Bash / macOS / Linux
for f in sql/schema.sql sql/02_device_task.sql sql/03_security.sql sql/04_device_status.sql sql/05_command.sql sql/06_contract.sql sql/07_dedup_event_time.sql sql/08_device_status_history.sql sql/09_dead_letter.sql; do
  docker exec -i my-mysql mysql -uroot -p123456 < "$f"
done
```

```powershell
# PowerShell
Get-Content ./sql/schema.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/02_device_task.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/03_security.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/04_device_status.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/05_command.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/06_contract.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/07_dedup_event_time.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/08_device_status_history.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/09_dead_letter.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
```

已有旧库升级时，按需执行尚未应用的脚本（均可重复执行，不会影响已有数据）：

```bash
for f in sql/03_security.sql sql/04_device_status.sql sql/05_command.sql sql/06_contract.sql sql/07_dedup_event_time.sql sql/08_device_status_history.sql sql/09_dead_letter.sql; do
  docker exec -i my-mysql mysql -uroot -p123456 < "$f"
done
```

> 设备在线状态功能依赖 `sql/04_device_status.sql` 新增的字段、索引与 `collector_status` 表，控制指令生命周期功能依赖 `sql/05_command.sql` 新增的 `device_command` 表；已有旧库在启动新版平台前必须先执行这两个脚本；`sql/03_security.sql` 仅旧库尚未包含安全模块时需要执行。

> 初始管理员账号 `admin` / `admin123` 仅用于本地开发与演示，部署或公网使用前请立即通过 `POST /api/auth/changePassword` 修改密码。

也可以直接使用本机 MySQL 客户端：

```bash
mysql -h127.0.0.1 -P3307 -uroot -p < sql/schema.sql
```

### 3. 创建应用配置

为避免泄露本地凭据，仓库在 `.gitignore` 中忽略了所有 `application.yaml`，同时提供了对应的示例文件。示例文件以 `.example.yaml` 结尾，Spring Boot 不会自动加载，只有复制并重命名为 `application.yaml` 后才会生效。

```bash
cp iot-platform/src/main/resources/application.example.yaml iot-platform/src/main/resources/application.yaml
cp modbus-driver/src/main/resources/application.example.yaml modbus-driver/src/main/resources/application.yaml
```

> 如果本地已经存在 `application.yaml`，请勿执行覆盖操作。

`iot-platform` 的示例配置通过 `MYSQL_ROOT_PASSWORD` 环境变量读取数据库密码，未设置时默认使用 `123456`，与 `.env.example` 保持一致。

示例配置还包含 `iot` 节点，用于覆盖 MQTT 连接参数、入库策略（Broker 地址、主题、客户端 ID、批量大小、重试退避、队列容量、死信目录等）、设备状态参数（`iot.device-status`：`heartbeat-timeout-ms` 默认 30000、`check-interval-ms` 默认 5000、`queue-capacity` 默认 10000、`batch-size` 默认 200）、指令生命周期参数（`iot.command`：`ack-timeout-ms` 默认 5000、`max-attempts` 默认 3、`scan-interval-ms` 默认 1000、`ack-queue-capacity` 默认 1000）、入库质量参数（`iot.ingest.quality`：注册表刷新间隔、未命中负缓存 TTL、汇总日志间隔）、死信重放参数（`iot.dead-letter`：`max-replay-attempts` 默认 5、`replay-batch-limit` 默认 50、`max-replay-batch-limit` 默认 200）、实时看板 WebSocket 参数（`iot.websocket`：`enabled` 默认 true、`path` 默认 `/ws/dashboard`、`auth-timeout-ms` 默认 5000、`max-sessions` 默认 200、`send-time-limit-ms` 默认 10000、`send-buffer-size-bytes` 默认 524288、`session-check-interval-ms` 默认 60000、推送线程池 `push-core-size`/`push-max-size`/`push-queue-capacity` 默认 2/4/2000、`max-text-message-bytes` 默认 8192）、安全参数（`iot.security`：Token 滑动过期 `token-ttl-seconds` 默认 7200、权限缓存 `perm-cache-ttl-seconds` 默认 1800）与审计线程池参数（`iot.audit`：`core-size` 默认 2、`max-size` 默认 8、`queue-capacity` 默认 200，队列满时由调用线程执行）。

安全模块新增 Redis 连接配置：

```yaml
spring:
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6380}   # 对应 Compose 中 my-redis 的 6380 端口
```

> 已有的本地 `application.yaml` 如果还没有 `spring.data.redis` 配置，请按上方补上 `port: 6380`（或使用本机 6379 上的 Redis 时显式写 `port: 6379`）；Spring Boot 未配置时默认连接 `localhost:6379`。其余参数未配置时使用默认值，不写也可正常启动。

设备在线状态相关新增配置（已有本地 `application.yaml` 未配置时均使用默认值，不写也可正常启动）：

```yaml
# iot-platform：MQTT 新增订阅主题与设备状态参数
iot:
  mqtt:
    heartbeat-topic: device/+/heartbeat
    collector-status-topic: collector/+/status
  device-status:
    heartbeat-timeout-ms: 30000   # 超过该时间未收到心跳判定 HEARTBEAT_TIMEOUT
    check-interval-ms: 5000       # 超时扫描间隔
    queue-capacity: 10000         # 状态信号有界队列容量
    batch-size: 200               # 消费线程单批处理信号数
```

```yaml
# modbus-driver：采集器标识与心跳周期
iot:
  collector:
    id: collector-01              # 必须非空且匹配 ^[A-Za-z0-9_-]+$，与 iot.mqtt.client-id 解耦
    heartbeat-interval-ms: 10000  # 心跳发布间隔
```

控制指令生命周期相关新增配置（已有本地 `application.yaml` 未配置时均使用默认值，不写也可正常启动）：

```yaml
# iot-platform：MQTT 指令 ACK 订阅主题与指令生命周期参数
iot:
  mqtt:
    command-ack-topic: device/+/cmd/ack
  command:
    ack-timeout-ms: 5000      # 单次指令等待 ACK 超时时间
    max-attempts: 3           # 最大尝试次数（含首次下发）
    scan-interval-ms: 1000    # 超时重试 / TIMEOUT 扫描间隔
    ack-queue-capacity: 1000  # 指令 ACK 有界队列容量
    offline-policy: lenient   # lenient=宽松(默认，等 ACK 超时)；strict=设备离线快速拒绝下发
```

```yaml
# modbus-driver：指令执行幂等缓存 TTL
iot:
  collector:
    command-dedup-ttl-ms: 120000  # 同一 commandId 终态结果缓存时间
```

MQTT 首次连接重试相关配置（已有本地 `application.yaml` 未配置时均使用默认值，不写也可正常启动）：

```yaml
# modbus-driver：首次连接重试（容忍 Broker 容器端口已监听但 MQTT 协议栈尚未就绪的启动竞态）
iot:
  mqtt:
    connect-attempts: 5             # 首次连接最大尝试次数（含首次），至少为 1
    connect-retry-base-delay-ms: 500  # 重试基础退避时间
    connect-retry-max-delay-ms: 5000  # 重试退避上限（指数退避 base→2×→4×… 封顶）
```

> 多实例部署说明：同一采集器只能运行一个实例；本地同时启动多个驱动实例时，每个实例必须配置不同的 `iot.collector.id` 与 `iot.mqtt.client-id`，否则 MQTT 会互相踢下线，心跳与遗嘱状态随之混乱。`iot.collector.id` 决定采集器状态主题 `collector/{collectorId}/status` 与设备心跳中的 `collectorId`，`iot.mqtt.client-id` 只是 MQTT 连接标识。

### 4. 启动应用

```bash
# 终端 1：平台后端（先启动，供驱动拉取配置）
cd iot-platform
mvn spring-boot:run

# 终端 2：边缘驱动（需确保 Modbus 模拟器已启动）
cd modbus-driver
mvn spring-boot:run
```

驱动默认每 30 秒拉取一次 `http://localhost:8080/api/collector/config`。平台未启动时驱动会记录告警并保留上一版配置，恢复后自动继续。

### 5. 验证链路

除 `POST /api/auth/login` 与 `GET /api/collector/config` 外，接口均需在请求头携带 `Authorization: Bearer <token>`。

```bash
# 1) 登录获取 Token（默认管理员 admin / admin123，仅本地开发使用）
curl -s -X POST "http://localhost:8080/api/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"admin123"}'
# 从返回 JSON 中取 token，后续命令用实际值替换 <token>

# 2) 查看当前用户与权限、设备与采集配置
curl -H "Authorization: Bearer <token>" "http://localhost:8080/api/auth/me"
curl -H "Authorization: Bearer <token>" "http://localhost:8080/api/devices"
curl "http://localhost:8080/api/collector/config"   # 白名单接口，无需 Token

# 3) 查询 sim-01 最近 10 条数据
curl -H "Authorization: Bearer <token>" "http://localhost:8080/api/devices/sim-01/data?limit=10"

# 4) 下发控制指令，将 sim-01 的 value 点位写为 888（点位需 writable=true）
#    返回 202 Accepted，响应包含 commandId、status=SENT、attempt
curl -i -X POST "http://localhost:8080/api/devices/sim-01/points/value/control" \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"value":888}'

# 5) 使用上一步返回的 commandId 查询指令执行状态（SENT -> SUCCESS / FAILED / TIMEOUT）
curl -H "Authorization: Bearer <token>" "http://localhost:8080/api/commands/<commandId>"

# 6) 查询操作审计日志（需要 log:view 权限）
curl -H "Authorization: Bearer <token>" "http://localhost:8080/api/audit/logs?page=1&size=10"
```

新库由 `sql/02_device_task.sql` 初始化时 `sim-01/value` 已设为可写；已有旧库如仍为只读，可通过 `PUT /api/devices/sim-01/points/value` 将 `writable` 设为 `true`。

等待约 5 秒后再次查询，`metricValue` 应变为 `888`。也可以在 EMQX 控制台的 WebSocket 客户端中订阅 `device/sim-01/data` 观察实时报文，报文中包含 `deviceId`、`pointKey` 与 `value`；订阅 `device/sim-01/cmd` 可观察带 `commandId`、`attempt`、`expiresAt` 的下发报文，订阅 `device/sim-01/cmd/ack` 可观察驱动回执（`SUCCESS` 或带 `errorCode/retryable` 的 `FAILED`）。

驱动启动并发布首条心跳后，`GET /api/devices/sim-01` 会返回设备在线状态字段：`online=true`、`reachable`、`lastHeartbeatAt`、`lastCollectSuccessAt`、`collectorId`，离线后还会记录 `offlineAt` 与 `offlineReason`。在 EMQX 控制台订阅 `device/sim-01/heartbeat` 可观察心跳报文，订阅 `collector/collector-01/status` 可立即收到 retained 的 `ONLINE/CONNECTED` 状态；停止驱动后应收到 `OFFLINE/SHUTDOWN`，异常断线时由 Broker 发布遗嘱 `OFFLINE/LWT`。

### 6. 运行测试

```bash
cd iot-platform
mvn test

cd modbus-driver
mvn test
```

- 纯单元测试（JUnit/Mockito）不依赖外部环境；
- Spring 上下文测试使用 Testcontainers（`mysql:8.0`、`emqx/emqx:6.3.3`、`redis:7`）自动拉起临时容器并在随机端口运行，`iot-platform` 使用仓库根目录 `sql/` 下全部脚本（含 `03_security.sql`、`04_device_status.sql`、`05_command.sql`）初始化测试库；只需本机 Docker 可用，无需先启动 Compose 基础设施，首次运行需拉取对应镜像；
- 测试使用 `test` profile（`src/test/resources/application-test.yaml`），数据源、MQTT 与 Redis 地址由容器动态注入，不依赖本地 `application.yaml`；驱动测试通过测试内本地 HTTP 桩服务返回空采集配置，不会访问本机 `8080`；
- `SecurityIntegrationTest` 覆盖：白名单与 401 响应结构、登录 / 当前用户 / 登出、`operator` 角色只读与 403、修改密码后旧 Token 失效、写操作成功与失败审计日志异步落库及分页查询、RBAC 增删改与权限缓存主动失效；
- `DeviceStatusIntegrationTest` 与 `DeviceStatusIngestorTest` 覆盖：心跳上线 / 可达性 / 超时离线、采集器 retained 状态与时间戳乱序丢弃、`LWT` / `SHUTDOWN` 下线、禁用 / 重新启用 / 删除边界，以及心跳按设备合并仅保留最新；驱动侧 `MqttGatewayTest` / `MqttGatewayIntegrationTest` / `HeartbeatPublisherTest` / `CollectorTaskExecutorTest` 覆盖 `collectorId` 校验、LWT 遗嘱与 retained 状态发布、心跳报文、采集健康跟踪与停机发布 `SHUTDOWN`；
- `CommandAckIngestorTest`、`DeviceCommandIntegrationTest` 与 `DataSubscriberTest` 覆盖：控制接口 `202` 受理与 MQTT 下发、MQTT `SUCCESS` ACK 与重复/陈旧 ACK 忽略、无 ACK 重试至 `TIMEOUT` 及迟到 ACK 覆盖（`lateAck=true`、保留 `timeoutAt`）、可重试失败记录并触发重试、永久失败与达到最大尝试次数终止、ACK 入队校验与队列满恢复、控制权限与参数校验边界；驱动侧 `CommandHandlerTest` 与 `MqttGatewayIntegrationTest` 覆盖 `command-handler` 线程执行、ACK 发布、驱动幂等缓存与 TTL、过期指令及错误分类（永久失败 / 可重试失败）；
- 测试容器与 Compose 的 `3307/1883` 端口、`iot-project_mysql-data` 数据卷相互独立，测试结束后由 Testcontainers Ryuk 自动清理；
- `DashboardWebSocketIntegrationTest` 以 `RANDOM_PORT` 启动真实 servlet 容器并用 `StandardWebSocketClient` 建连，覆盖握手 `401`/`403`、query token 与首帧 auth、认证超时 `4002` 关闭、按设备与主题订阅过滤、`data`/`device_status`/`command_status` 端到端推送，以及容器空闲超时与文本缓冲参数生效断言；该上下文用 `@MockBean` 屏蔽 `DataSubscriber`，避免与共享上下文争用同一 MQTT `clientId`，业务入口直接调用服务方法（与 MQTT 回调同一链路）；`ws` 包下单元测试覆盖会话权限裁剪、过滤集合语义、慢客户端缓冲超限断开且不阻塞其他会话、推送分组与队列满丢弃计数、控制帧协议边界、回滚不推/提交后才推/无事务 fallback 的事务语义、传输异常清理与停机会话清理、Origin 默认同源与容器参数配置；
- 只跑不依赖 Docker 的单元测试时可显式指定类，例如 `mvn -q -Dtest=IngestMessageValidatorTest test`。

## API 说明

管理接口成功时直接返回实体 JSON（不额外包裹 `code/message/data`）；失败时由全局异常处理统一返回 `ApiError`。

认证方式：除白名单 `POST /api/auth/login` 与 `GET /api/collector/config` 外，所有接口需携带请求头 `Authorization: Bearer <token>`（也兼容直接传 token）。未携带或 Token 失效返回 `401`，权限不足返回 `403`，Redis 不可用返回 `503`，响应体仍为 `ApiError`。Token 为随机不透明字符串，服务端在 Redis 中保存会话（`token:{token}`），滑动续期 7200s；登出、修改密码、禁用或删除用户时对应 Token 立即失效。WebSocket 握手路径 `/ws/dashboard` 也在 `AuthFilter` 白名单内（浏览器无法自定义请求头），其鉴权由握手拦截器的 query token 或首帧 auth 完成，详见「实时看板 WebSocket」。

### API 文档（OpenAPI 3 / Swagger UI）

平台集成 springdoc-openapi 2.6.0（对应 Spring Boot 3.3），启动后可在浏览器查看接口契约并直接调试：

- Swagger UI：`http://localhost:8080/swagger-ui.html`
- OpenAPI JSON：`http://localhost:8080/v3/api-docs`

文档端点为白名单，仅需 `GET` 即可访问，无需 Token；文档内已声明全局 `bearerAuth`（Bearer Token），调试写接口时点击 Authorize 填入 `POST /api/auth/login` 返回的 token 即可。每个接口按 `@RequirePerm` 标注所需权限，错误响应结构见 `ApiError`。

### 统一响应与分页契约

所有业务接口的成功响应统一包裹为 `ApiResponse{code,message,data,timestamp}`，其中 `code=0` 表示成功、`data` 为业务正文、`timestamp` 为 ISO-8601 UTC 时间；错误响应为 `ApiError{code,status,error,message,path,timestamp}`（`code` 非 0，通常等于 HTTP 状态码）。调用方可用 `code` 是否为 0 快速分流。以下端点保持原始结构、不参与包裹：驱动拉取的 `GET /api/collector/config`（采集器按 `CollectorConfigResponse` 直接解析）、OpenAPI 文档端点、无响应体的 `204` 接口。

列表接口（设备 / 点位 / 任务 / 用户 / 角色 / 权限 / 审计日志）统一分页：接受 `page`（默认 1）、`size`（默认 20，最大 100）查询参数，返回 `PageResult{records,total,page,size}`（包裹后位于 `data` 内）。分页参数在 `PageRequest` 中做边界收敛（page≥1、1≤size≤100），过滤与排序下推到 SQL。内部控制逻辑（如指令覆盖校验、采集器配置快照）仍使用全量查询方法，不受分页参数影响。

### 认证与账号

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/login` | 白名单；校验用户名密码与账号状态（禁用账号返回 `403`），返回 `token`、`tokenType=Bearer`、`expiresInSeconds`、`userId`、`username`、`nickname`；密码错误统一返回 `401`「用户名或密码错误」 |
| POST | `/api/auth/logout` | 注销当前 Token，返回 `204` |
| GET | `/api/auth/me` | 当前用户信息与权限标识列表 `permList` |
| POST | `/api/auth/changePassword` | 校验原密码、`confirmPassword` 与新密码长度，更新 BCrypt 密码后注销该用户全部 Token（需重新登录），返回 `204` |

### 用户 / 角色 / 权限管理（RBAC）

| 模块 | 方法与路径 | 所需权限 | 说明 |
| --- | --- | --- | --- |
| 用户 | GET `/api/users` | `user:view` | 用户列表（含 `roleIds`，不返回密码） |
| 用户 | POST `/api/users` | `user:add` | 创建用户（`username`、`password` 必填，密码 6-64 位；创建后暂无角色），返回 `201`；记录审计 |
| 用户 | PUT `/api/users/{userId}` | `user:update` | 修改 `nickname` / `email` / `status`（0 禁用、1 启用；禁用会踢出该用户全部 Token）；记录审计 |
| 用户 | DELETE `/api/users/{userId}` | `user:delete` | 删除用户并清理角色关联与 Token，不能删除当前登录用户，返回 `204`；记录审计 |
| 用户 | PUT `/api/users/{userId}/roles` | `user:assignRole` | 覆盖式分配角色（`{"roleIds":[...]}`），清除该用户权限缓存，返回 `204`；记录审计 |
| 角色 | GET `/api/roles` | `role:view` | 角色列表 |
| 角色 | POST `/api/roles` | `role:add` | 创建角色（`roleName`、`roleKey` 唯一），返回 `201`；记录审计 |
| 角色 | PUT `/api/roles/{roleId}` | `role:update` | 修改角色名称与标识（内置 `admin` 角色的 `roleKey` 不可改）；记录审计 |
| 角色 | DELETE `/api/roles/{roleId}` | `role:delete` | 删除角色并清理角色权限、用户角色关联，清除受影响用户权限缓存；内置 `admin` 角色不可删除；记录审计 |
| 角色 | PUT `/api/roles/{roleId}/permissions` | `role:assignPerm` | 覆盖式分配权限（`{"permIds":[...]}`），清除受影响用户的权限缓存，返回 `204`；记录审计 |
| 权限 | GET `/api/permissions` | `perm:view` | 权限列表 |
| 权限 | POST `/api/permissions` | `perm:add` | 创建权限（`permKey` 唯一，`status` 默认 1），返回 `201`；记录审计 |
| 权限 | PUT `/api/permissions/{permId}` | `perm:update` | 修改权限标识、名称与状态；修改 `permKey` 或 `status` 时清除受影响用户权限缓存；记录审计 |
| 权限 | DELETE `/api/permissions/{permId}` | `perm:delete` | 删除权限并清理角色权限关联，清除受影响用户权限缓存，返回 `204`；记录审计 |

### 操作审计

| 方法 | 路径 | 参数 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/audit/logs` | `page`（默认 1）、`size`（默认 20，最大 100）、`userId`、`module`、`isSuccess`（1 成功 / 0 失败） | 需 `log:view` 权限；按 id 倒序分页返回 `PageResult{records,total,page,size}` |

审计记录字段：`id`、`logId`（UUID，唯一索引幂等去重）、`userId`、`userName`、`module`（设备管理 / 点位管理 / 采集任务 / 远程控制 / 用户管理 / 角色管理 / 权限管理）、`action`、`requestUrl`、`requestMethod`、`ip`（优先 `X-Forwarded-For` / `X-Real-IP`）、`requestParams`、`responseResult`（超长截断为 4000 字符）、`isSuccess`、`errorMsg`（失败原因，截断为 1000 字符）、`costTime`（毫秒）、`createTime`。带 `@OperateLog` 的写操作无论成功或抛出业务异常都会记录（失败时 `isSuccess=0` 并记录 `errorMsg`）；被权限拦截器拒绝的 `403` 请求未进入控制器，不产生审计记录。

### 接口权限一览

| 接口 | 所需权限 |
| --- | --- |
| `GET /api/devices`、`GET /api/devices/{deviceId}` | `device:view` |
| `POST /api/devices`；`PUT` / `DELETE /api/devices/{deviceId}` | `device:add`；`device:update`、`device:delete`（写操作记录审计） |
| `GET /api/devices/{deviceId}/points`；`POST` / `PUT` / `DELETE` 点位 | `point:view`；`point:add`、`point:update`、`point:delete`（写操作记录审计） |
| `GET /api/devices/{deviceId}/tasks`；`POST` / `PUT` / `DELETE` 任务 | `task:view`；`task:add`、`task:update`、`task:delete`（写操作记录审计） |
| `GET /api/devices/{deviceId}/data` | `data:view` |
| `POST /api/devices/{deviceId}/points/{pointKey}/control` | `control:execute`（记录审计） |
| `GET /api/commands/{commandId}` | `command:query` |
| `GET /api/dead-letters`、`GET /api/dead-letters/{id}` | `deadletter:view` |
| `POST /api/dead-letters/{id}/replay`、`POST /api/dead-letters/replay`、`POST /api/dead-letters/{id}/abandon` | `deadletter:replay`（记录审计） |
| `GET /api/audit/logs` | `log:view` |
| `GET /api/collector/config`、`POST /api/auth/login` | 白名单，无需 Token |
| `GET /ws/dashboard`（WebSocket 握手） | `AuthFilter` 放行；由握手 query token 或首帧 auth 鉴权，主题按 `data:view`/`device:view`/`command:query` 裁剪 |

内置角色：`admin`（超级管理员）拥有全部 32 项权限；`operator`（操作员）拥有 `device:view`、`point:view`、`task:view`、`data:view`、`control:execute`、`command:query`，可查看设备 / 点位 / 任务 / 历史数据，下发控制指令并查询指令执行状态（下发与查询权限已拆分），不能执行任何增删改与安全、审计查询，也不能查看或处置死信。

### 设备管理

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/devices?page=1&size=20` | 设备列表，分页返回 `PageResult<Device>`（`size` 最大 100） |
| POST | `/api/devices` | 新建设备，返回 `201` |
| GET | `/api/devices/{deviceId}` | 查询单个设备 |
| PUT | `/api/devices/{deviceId}` | 更新设备，`deviceId` 不可修改 |
| DELETE | `/api/devices/{deviceId}?cascade=false` | 存在点位或任务时返回 `409`；`cascade=true` 时事务级联删除，返回 `204` |

设备响应除基础配置字段外，还包含在线状态字段：`online`（是否在线）、`reachable`（最近一次心跳上报的 Modbus 可达性）、`lastHeartbeatAt`（最近一次心跳接收时间）、`lastCollectSuccessAt`（最近一次采集成功时间）、`offlineAt`、`offlineReason`（`HEARTBEAT_TIMEOUT` / `LWT` / `SHUTDOWN` / `COLLECTOR_OFFLINE` / `DISABLED`）与 `collectorId`（最近上报心跳的采集器）。更新设备不会用请求快照覆盖这些状态字段；禁用设备会立即置为离线并记录 `DISABLED`，重新启用不会清空历史离线信息，下一次新心跳到达后恢复在线。

### 点位管理

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/devices/{deviceId}/points` | 点位列表（按寄存器地址、`pointKey` 排序） |
| POST | `/api/devices/{deviceId}/points` | 新建点位，返回 `201` |
| PUT | `/api/devices/{deviceId}/points/{pointKey}` | 更新点位，`pointKey` 不可修改 |
| DELETE | `/api/devices/{deviceId}/points/{pointKey}` | 删除点位，返回 `204` |

### 采集任务

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/devices/{deviceId}/tasks` | 任务列表 |
| POST | `/api/devices/{deviceId}/tasks` | 新建任务，返回 `201` |
| PUT | `/api/devices/{deviceId}/tasks/{taskId}` | 更新任务，任务 ID 不可修改 |
| DELETE | `/api/devices/{deviceId}/tasks/{taskId}` | 删除任务，返回 `204` |

### 数据、配置与控制

| 方法 | 路径 | 参数 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/collector/config` | - | 驱动拉取的配置快照 |
| GET | `/api/devices/{deviceId}/data` | `pointKey`：点位标识（可选）；`from`、`to`：ISO-8601 时间（可选）；`limit`：默认 100，最大 500 | 按接收时间倒序返回历史数据，可按点位过滤 |
| POST | `/api/devices/{deviceId}/points/{pointKey}/control` | JSON 请求体：`{"value": 888}`，`value` 必填、支持小数 | 校验设备与点位启用、`writable=true`、点位被启用任务覆盖及控制值范围/缩放换算后，落库 `device_command`（`SENT`）并向 `device/{deviceId}/cmd` 发布带 `commandId/attempt/issuedAt/expiresAt` 的指令，返回 `202 Accepted` |
| GET | `/api/commands/{commandId}` | - | 需 `command:query` 权限；查询指令当前状态、尝试次数、错误信息、`lateAck` 与各时间戳 |
| GET | `/api/commands` | `page`/`size`（默认 1/20）、`deviceId`（可选）、`status`（可选） | 需 `command:query` 权限；分页查询指令，按创建时间倒序，可按设备与状态过滤 |
| POST | `/api/commands/{commandId}/cancel` | - | 需 `control:execute` 权限；仅 `SENT` 可取消，置 `CANCELLED`（`errorCode=CANCELLED`），返回更新后的状态 |
| POST | `/api/commands/{commandId}/retry` | - | 需 `control:execute` 权限；仅 `FAILED/TIMEOUT/CANCELLED` 可重试，按原参数新建 `commandId` 并返回 `202` |
| GET | `/api/devices/{deviceId}/status/history` | `page`/`size`（默认 1/20） | 需 `device:view` 权限；分页查询设备 `online` 状态翻转历史 |
| GET | `/api/dead-letters` | `page`/`size`（默认 1/20）、`deviceId`、`errorType`、`status`（均可选） | 需 `deadletter:view` 权限；分页查询死信，按进入死信时间倒序；`status` 取 `PENDING/RESOLVED/ABANDONED`，`errorType` 取 `DATA/UNKNOWN/QUEUE_OVERFLOW`，非法值返回 `400` |
| GET | `/api/dead-letters/{id}` | - | 需 `deadletter:view` 权限；查询死信详情，含 `attempts`、`replayCount`、`replayable`、`lastError` 与各时间戳；不存在返回 `404` |
| POST | `/api/dead-letters/{id}/replay` | - | 需 `deadletter:replay` 权限；人工重放单条死信，返回 `202`；仅 `PENDING` 且未达重放上限可重放，否则 `409`；成功置 `RESOLVED`，失败原地累加 `replayCount`（耗尽则 `ABANDONED`），不新增死信行 |
| POST | `/api/dead-letters/replay` | JSON 请求体（可选）：`{"ids":[1,2]}` 或 `{"deviceId":"sim-01","errorType":"DATA","limit":50}` | 需 `deadletter:replay` 权限；批量人工重放，返回 `202` 与 `requested/succeeded/failed/abandoned/skipped` 汇总；不传 `ids` 时按过滤条件取 `PENDING` 候选，`limit` 默认 50、上限 200 |
| POST | `/api/dead-letters/{id}/abandon` | `reason`（可选） | 需 `deadletter:replay` 权限；人工放弃，置 `ABANDONED` 终态，后续重放一律 `409` |

请求字段约定：

- **设备**：`deviceId`（创建时必填，仅字母、数字、`_`、`-`）、`deviceName`、`host` 必填；`protocol` 默认 `MODBUS_TCP`（当前唯一支持）、`port` 默认 `502`、`slaveId` 默认 `1`、`enabled` 默认 `true`。
- **点位**：`pointKey`（创建时必填）、`pointName`、`registerAddress` 必填；`dataType` 支持 `UINT16 / INT16 / UINT32 / INT32 / FLOAT32`，16 位占 1 个寄存器、32 位占 2 个，`registerCount` 省略时按类型推断；`byteOrder` 默认 `ABCD`；`scaleFactor` 默认 `1`、`valueOffset` 默认 `0`；`writable` 默认 `false`、`enabled` 默认 `true`。
- **任务**：`taskName`、`startAddress`、`registerCount` 必填；`pollIntervalMs` 默认 `5000`（最小 100）；`enabled` 默认 `true`。

带时间范围的查询示例：

```bash
curl "http://localhost:8080/api/devices/sim-01/data?from=2026-12-05T00:00:00Z&to=2026-12-05T23:59:59Z&limit=100"

# 只查询 value 点位
curl "http://localhost:8080/api/devices/sim-01/data?pointKey=value&limit=10"
```

数据响应示例：

```json
[
  {
    "id": 1,
    "deviceId": "sim-01",
    "pointKey": "value",
    "metricValue": 888.0,
    "receivedAt": "2026-12-05T10:00:00"
  }
]
```

错误响应示例：

```json
{
  "timestamp": "2026-12-14T08:23:41.958Z",
  "status": 409,
  "error": "Conflict",
  "message": "设备仍有点位 1 个、采集任务 1 个，使用 cascade=true 级联删除",
  "path": "/api/devices/verify-01"
}
```

管理接口常见状态码：`400` 参数校验失败或请求体格式错误、`401` 未登录或 Token 失效、`403` 权限不足或账号被禁用、`404` 资源不存在、`409` 唯一键冲突或存在子资源、`500` 未预期异常、`503` 认证服务（Redis）不可用。

控制接口返回示例（`202 Accepted`）：

```json
{
  "commandId": "0d5a6a1e-6f0e-4f4e-9d6a-2a0f6f5f9c11",
  "deviceId": "sim-01",
  "pointKey": "value",
  "value": 888,
  "status": "SENT",
  "attempt": 1,
  "topic": "device/sim-01/cmd"
}
```

指令状态查询响应示例（`GET /api/commands/{commandId}`）：

```json
{
  "commandId": "0d5a6a1e-6f0e-4f4e-9d6a-2a0f6f5f9c11",
  "deviceId": "sim-01",
  "pointKey": "value",
  "value": 888,
  "status": "SUCCESS",
  "attempt": 1,
  "maxAttempts": 3,
  "errorCode": null,
  "errorMessage": null,
  "lateAck": false,
  "createdAt": "2026-12-20T10:00:00.123",
  "lastSentAt": "2026-12-20T10:00:00.123",
  "ackedAt": "2026-12-20T10:00:00.456",
  "timeoutAt": null
}
```

- 控制接口状态码：`400` 请求体缺失或 `value` 为空，或控制值按点位 `scaleFactor / valueOffset` 换算后不是整数、超出点位数据类型范围；`404` 设备或点位不存在；`409` 设备 / 点位已禁用、点位 `writable=false`、点位未被启用的采集任务覆盖或点位配置异常；`503` 仅当 MQTT 控制发布端未连接（此时不创建指令记录）。指令落库后首次发布失败仍返回 `202`，由超时扫描任务按重试间隔重新发布。
- 返回 `202` 只代表平台已校验并记录指令，不代表设备已执行；执行结果通过 `GET /api/commands/{commandId}` 查询，未知 `commandId` 返回 `404`。
- 指令状态机：`SENT`（已落库并已尝试首次发布）→ `SUCCESS` / `FAILED` / `TIMEOUT`。`SENT` 状态下单次等待 `ack-timeout-ms`（默认 5000ms），超时后若 `attempt < max-attempts`（默认 3）则递增 `attempt` 重发；达到最大尝试次数仍无有效 ACK 则置为 `TIMEOUT`（`errorCode=ACK_TIMEOUT`）。指令 `expiresAt = 创建时间 + ackTimeoutMs * maxAttempts + 5s`，驱动对过期指令返回永久失败 `COMMAND_EXPIRED`。
- 驱动 ACK 处理（attempt 校验辨析）：`SUCCESS` ACK **不校验 `attempt`**——`SENT` 或 `TIMEOUT` 状态下任意 attempt 的成功 ACK 都会把状态收敛为 `SUCCESS`（语义：设备已成功执行即采纳，不因迟到的旧 attempt 而否定）；`FAILED` ACK **仅接受与当前 `attempt` 相同**的尝试，`SENT` 下 `retryable=false` 或已达最大尝试次数置终态 `FAILED`、`retryable=true` 仅记录错误信息并保持 `SENT` 等待重试，`TIMEOUT` 下同 attempt 的失败 ACK 置 `FAILED`；`TIMEOUT` 后到达的成功/同 attempt 失败 ACK 覆盖状态时置 `lateAck=true` 并保留 `timeoutAt`。
- "仅覆盖一次"的真实机制：不是靠 attempt 条件，而是靠**状态机终态隔离**——`TIMEOUT → SUCCESS/FAILED` 后进入终态，后续所有 ACK（无论 attempt）都落在 else 分支被忽略，因此 `ackedAt` 与 `lateAck=1` 只会写入一次。终态重复 ACK、陈旧 attempt 的失败 ACK、主题与报文 `deviceId` 不一致或未知 `commandId` 的 ACK 均被忽略。
- 离线设备策略：`lenient`（默认）不做 fail-fast，仍按 ACK 超时与最大尝试次数推进；`strict` 模式在 `sendCommand` 校验阶段检测设备 `online`，离线即 `409` 拒绝且不创建指令记录。驱动未刷新配置、通道忙或设备不可达等场景由 ACK 或超时体现。

## 实时看板 WebSocket

仅提供后端推送能力，不含任何前端实现。端点 `GET /ws/dashboard`（升级为 WebSocket），由 `iot.websocket.path` 配置。

### 鉴权

浏览器原生 WebSocket 无法自定义请求头，因此提供两种等价方式：

1. **query token**：`ws://host:port/ws/dashboard?token=<登录返回的 token>`，握手期即校验，失败直接返回 `401`（token 无效）/ `403`（无任何看板权限）/ `503`（会话数达上限或认证服务不可用），不建立连接。
2. **首帧 auth**：不带 token 建连后，在 `iot.websocket.auth-timeout-ms`（默认 5000ms）内发送 `{"type":"auth","token":"..."}`；超时未认证由服务端以 `4002` 关闭，认证失败以 `4001` 关闭。对 token 落 URL/访问日志敏感的场景用此方式。

握手同时做 Origin 校验：`allowed-origins` 默认为空，**仅放行同源请求**；跨域前端需显式配置域名白名单（如 `["https://dash.example.com"]`），`"*"` 放开全部，仅限开发环境。生产部署建议 HTTPS/wss。

可订阅主题复用既有权限，不新增权限种子：`data` → `data:view`，`device_status` → `device:view`，`command_status` → `command:query`。会话只能收到自身权限允许的主题；已建连会话按 `session-check-interval-ms`（默认 60s）复核 token 与权限，失效以 `4003` 关闭，权限收窄即时生效。

### 下行信封

所有下行消息统一为 `{"type":..., "timestamp":<epoch 毫秒>, "payload":{...}}`。

| type | 触发时机 | payload |
| --- | --- | --- |
| `welcome` | 认证成功 | `sessionId`、`username`、`allowedTopics`、当前 `deviceIds`/`topics` 过滤 |
| `data` | 一批数据**成功入库后**（含逐条降级中成功的部分），按 `deviceId` 分组下发 | `deviceId`、`items[{deviceId,pointKey,value,eventTime,receivedAt}]` |
| `device_status` | `online` 真正翻转（心跳上线、采集器离线、禁用、心跳超时），与状态历史同源 | `deviceId`、`online`、`reachable`、`offlineReason`、`collectorId`、`changedAt` |
| `command_status` | 指令受理、ACK、迟到 ACK、超时、取消、重试递增 attempt | 复用 `GET /api/commands/{commandId}` 的响应结构 |
| `subscribed` / `unsubscribed` | 订阅变更回执 | 变更后的 `deviceIds`、`topics` |
| `pong` | 回应 `ping` | `{}` |
| `error` | 协议或权限错误 | `code`、`message` |

### 上行控制帧

```json
{"type":"auth","token":"<token>"}
{"type":"subscribe","deviceIds":["sim-01"],"types":["data","device_status"]}
{"type":"unsubscribe","deviceIds":["sim-01"]}
{"type":"ping"}
```

过滤语义：`deviceIds`/`topics` **缺省（不传）表示该维度不变**，**空数组表示重置为不过滤**，非空数组在 `subscribe` 时取并集、`unsubscribe` 时取差集。两个维度都为空即默认全量订阅。未知主题或越权主题返回 `error`（`code=BAD_SUBSCRIPTION`）且不改动既有过滤。

### 可靠性与背压

- 业务侧只发布领域事件，监听器统一 `AFTER_COMMIT`（`fallbackExecution=true`）：**事务提交后才推**，回滚不推；无事务场景（入库 flush 已提交、指令扫描）照常执行。
- 推送走独立线程池（`push-core-size`/`push-max-size`/`push-queue-capacity`），队列满即丢弃并累计计数、节流告警，**绝不阻塞 MQTT 回调线程或入库 flush**。
- 单会话由 `ConcurrentWebSocketSessionDecorator` 保护：发送耗时超 `send-time-limit-ms`（默认 10s）或待发缓冲超 `send-buffer-size-bytes`（默认 512KB）即判定会话不可靠并主动断开，避免慢客户端拖垮全局。
- 容器级空闲超时 `session-idle-timeout-ms`（默认 120s）：空闲连接由容器断开；上行文本帧缓冲上限 `max-text-message-bytes`（默认 8KB）。
- 优雅停机：应用停机时 `@PreDestroy` 以 `1001 GOING_AWAY` 关闭全部看板会话并清空注册表，推送线程池由 Spring 生命周期关闭。
- 无会话连接时跳过序列化，零开销。

## MQTT 主题约定

| 主题 | 方向 | Payload 示例 |
| --- | --- | --- |
| `device/{deviceId}/data` | 驱动 → 平台 | `{"deviceId":"sim-01","pointKey":"value","value":888}` |
| `device/{deviceId}/cmd` | 平台 → 驱动 | `{"commandId":"0d5a6a1e-6f0e-4f4e-9d6a-2a0f6f5f9c11","pointKey":"value","value":888,"attempt":1,"issuedAt":1734480000000,"expiresAt":1734480015000}` |
| `device/{deviceId}/cmd/ack` | 驱动 → 平台 | `{"commandId":"0d5a6a1e-6f0e-4f4e-9d6a-2a0f6f5f9c11","deviceId":"sim-01","status":"SUCCESS","errorCode":null,"errorMessage":null,"retryable":false,"attempt":1,"collectorId":"collector-01","timestamp":1734480000456}` |
| `device/{deviceId}/heartbeat` | 驱动 → 平台 | `{"deviceId":"sim-01","collectorId":"collector-01","timestamp":1734480000000,"modbusReachable":true,"lastCollectSuccessAt":1734479990000}` |
| `collector/{collectorId}/status` | 驱动 → 平台（retained） | `{"collectorId":"collector-01","status":"ONLINE","reason":"CONNECTED","timestamp":1734480000000}` |

平台订阅 `device/+/data`，每个报文按 `deviceId + pointKey` 入库；同时订阅 `device/+/cmd/ack` 更新指令状态。驱动订阅 `device/+/cmd`，按主题中的设备 ID 与报文 `pointKey` 定位点位并执行写入，结果发布到 `device/{deviceId}/cmd/ack`（QoS 1、非 retained）；无 `commandId` 的旧格式指令直接 WARN 丢弃、不执行也不回 ACK。

指令 / ACK 约定：

- **指令报文**：`commandId`（必填，最长 36）、`pointKey`、`value`、`attempt`（>=1）、`issuedAt`、`expiresAt`（毫秒时间戳，必填且 >0）；字段缺失或格式非法的报文 WARN 丢弃。
- **驱动执行与错误分类**：`command-handler` 单线程有界队列（容量 100）串行执行写入；`now > expiresAt` → `COMMAND_EXPIRED`，点位不存在 → `POINT_NOT_FOUND`，只读 → `POINT_READONLY`，值非法 → `INVALID_VALUE`（以上为永久失败 `retryable=false`）；设备不可达 → `DEVICE_UNREACHABLE`，通道忙 → `CHANNEL_BUSY`，Modbus IO 异常 → `MODBUS_IO_ERROR`（可重试 `retryable=true`）；Modbus 协议异常 → `MODBUS_PROTOCOL_ERROR`、其他异常 → `INTERNAL_ERROR`（永久失败 `retryable=false`）；`errorMessage` 截断至 255 字符。
- **驱动幂等缓存**：成功及确定性永久失败（`COMMAND_EXPIRED`、`POINT_NOT_FOUND`、`POINT_READONLY`、`INVALID_VALUE`）结果按 `commandId` 缓存（`iot.collector.command-dedup-ttl-ms` 默认 120000ms，上限 4096 条），重复投递命中缓存时按传入 `attempt` 重发 ACK、不再写 Modbus 或重复校验；可重试失败（`DEVICE_UNREACHABLE`、`CHANNEL_BUSY`、`MODBUS_IO_ERROR`）与 `MODBUS_PROTOCOL_ERROR`、`INTERNAL_ERROR` 不缓存，重试会重新执行。
- **平台 ACK 校验与入队**：`device/{deviceId}/cmd/ack` 必须为合法 JSON，`deviceId` 与主题一致，`commandId` 非空且不超过 36，`status` 为 `SUCCESS/FAILED`，`attempt >= 1`，`timestamp > 0`；`SUCCESS` 强制清空 `errorCode/errorMessage` 且 `retryable=false`，`FAILED` 的 `errorCode` 截断至 64、`errorMessage` 截断至 255；校验不通过的 ACK 直接丢弃。合法 ACK 放入容量 `ack-queue-capacity` 的有界队列，由单线程消费者按状态机条件更新，队列满时丢弃该 ACK 并 10 秒节流输出 WARN。

在线状态相关约定：

- **心跳**：平台订阅 `device/+/heartbeat`，校验 `deviceId` 与主题一致、`collectorId` 非空、`timestamp > 0`；驱动默认每 10 秒发布一次，`modbusReachable=false` 表示采集器在线但 Modbus 设备不可达，平台仍保持设备在线并更新 `reachable=0`、`lastCollectSuccessAt`（无成功记录时为 `null`）。心跳接收时间取平台接收时间，不取报文 `timestamp`。
- **采集器状态**：平台订阅 `collector/+/status`，驱动以 QoS 1 + retained 发布。连接成功与自动重连发布 `ONLINE/CONNECTED`，异常断线由 Broker 发布遗嘱 `OFFLINE/LWT`，优雅停机发布 `OFFLINE/SHUTDOWN` 后正常 disconnect；同一进程的连接、重连与遗嘱共用启动时固定的同一状态时间戳，停机 `SHUTDOWN` 使用停机时刻时间戳。
- **乱序与僵尸状态**：平台在 `collector_status` 表持久化每个 `collectorId` 最近接受的 `(status, reason, status_time)`，收到 `timestamp < status_time` 的迟到消息直接丢弃，`timestamp >= status_time` 则接受覆盖（相同时间戳按接收顺序）；`OFFLINE` 时仅在 reason 为 `LWT` / `SHUTDOWN` 时原样记录，其余归为 `COLLECTOR_OFFLINE`，并批量下线该采集器下在线且启用中的设备。
- **心跳校验与离线原因**：只有存在且 `enabled=1` 的设备会被心跳更新；禁用设备立即记录 `offline_reason='DISABLED'`，重新启用后需收到平台接收时间晚于禁用 `offline_at` 的新心跳才恢复在线；已删除或未知设备的心跳影响 0 行，静默忽略；超过 `heartbeat-timeout-ms` 未收到新心跳且仍在线的启用设备由定时扫描标记 `HEARTBEAT_TIMEOUT`。

入库校验规则（在 `onMessage` 入队前执行）：

- 报文必须是合法 JSON（`null`、空串、语法错误均拒绝），`deviceId` 非空，且与主题 `device/{deviceId}/data` 中的设备号一致；`pointKey` 缺失或空白时沿用兼容规则回落为 `value`；
- 设备必须存在且启用，点位必须存在于该设备下且启用；主题/报文设备号不一致、未知设备、未知点位、禁用设备、禁用点位分别对应拒绝原因 `DEVICE_MISMATCH`、`UNKNOWN_DEVICE`、`UNKNOWN_POINT`、`DEVICE_DISABLED`、`POINT_DISABLED`，另有 `INVALID_JSON`、`INVALID_DEVICE_ID`、`REGISTRY_UNAVAILABLE`；
- 被拒绝的数据在入队前丢弃，不写 `device_data`、不占用队列、不进入死信；日志按 `reason + deviceId + pointKey` 60 秒节流输出 WARN，并每 60 秒输出一次接收/拒绝汇总；
- 判定基于内存注册表快照（启动加载 + 默认每 30 秒刷新 + 管理接口增删改提交后立即刷新），正常报文不查询数据库；快照未命中时回源数据库一次，无效结果进入默认 5 秒的短 TTL 负缓存，回源失败按 `REGISTRY_UNAVAILABLE` 拒绝；
- 校验只发生在接收时刻，已入队的数据不会因之后禁用点位而回溯丢弃；删除设备或点位不会删除历史数据。

## 设计要点

- **削峰填谷**：MQTT 回调只做解析与入队，`ConcurrentLinkedQueue` 缓冲突发数据，`@Scheduled` 定时批量落库，配合 JDBC `rewriteBatchedStatements=true` 降低数据库写入压力。
- **半双工保护**：Modbus 总线在同一时刻只允许一个请求，采集线程与指令执行线程（`command-handler` 单线程有界队列）共用 `ReentrantLock`，避免读写交错导致响应错乱。
- **消息可靠性**：数据上报与控制指令均使用 QoS 1，订阅端 `cleanSession=false`，Broker 与客户端重连后可恢复订阅关系（at-least-once 语义）；驱动对终态指令结果做进程内短时幂等缓存，抵消 MQTT 重投导致的重复写寄存器。
- **首次连接重试**：驱动启动时若 Broker 刚监听端口但 MQTT 协议栈尚未就绪（典型如 Testcontainers/Compose 中 EMQX 容器已 `started` 但握手失败报 `Connection lost / EOFException`），首次连接按指数退避重试（默认 5 次、500ms→5s 封顶）而非立即失败；每次重试重建客户端与线程池以隔离半连接状态，成功路径仅订阅与发布一次状态；重试耗尽后抛出最后一次异常，交由 Spring 上下文启动失败处理。该机制只作用于首次连接，建连成功后的断线仍由 Paho `automaticReconnect` 处理。
- **入库可靠性**：批量插入由 `TransactionTemplate` 保证原子性；连接类异常整批回队并按 1s→30s 指数退避重试，期间不访问数据库；数据类异常降级为逐条写入，单条重试 3 次后写入 `device_data_dead_letter` 死信表，避免脏数据阻塞流水线。
- **死信治理与防循环**：死信主存储为 MySQL，唯一键 `(device_id, point_key, event_time)` 与 `device_data` 幂等键一致，同一条数据重复失败只 UPSERT 同一行（`attempts` 取历史最大值），不会无限堆积；写表失败时降级追加 `data/dead-letter/yyyy-MM-dd.jsonl`，保证数据库故障期间死信不丢。重放由人工触发，走独立事务直接调用幂等单行插入，**不经内存缓冲队列**，因此不会触发 `QUEUE_OVERFLOW` 二次死信；重放前用 `WHERE status='PENDING' AND replay_count < max` 条件更新原子抢占额度，失败只更新当前行的 `lastError/replayCount`，达上限（默认 5）转 `ABANDONED` 终态并拒绝后续重放。入库侧 UPSERT 刻意不改写 `status` 与 `replay_count`，因此 `RESOLVED`/`ABANDONED` 终态不会被后续失败复活——这是"重放失败 → 新死信 → 再重放"循环被彻底切断的关键。
- **入库质量检查**：MQTT 回调线程只读取不可变内存快照，不逐条查库；设备或点位变更在管理事务提交后触发快照刷新，变更立即生效。质量拒绝与持久化失败严格分离：未知/禁用数据属于契约违规，直接丢弃并计入质量统计；死信仅用于“数据合法但落库失败、可重放”的场景。
- **配置驱动采集**：平台以数据库为准生成配置快照；驱动定时轮询并按版本号热更新任务，新增设备或任务无需重启驱动。
- **管理一致性**：设备、点位、任务的创建/更新/删除均使用事务；唯一键冲突返回 `409`，删除设备默认保护子资源，`cascade=true` 时才级联清理。
- **点位级控制**：配置快照携带 `writable`，变更会触发热更新；平台在发布前校验点位被启用且参数有效的采集任务完整覆盖，并按 `dataType / scaleFactor / valueOffset` 同步校验控制值范围与缩放换算，非法值直接返回 `400/409`；驱动按点位 `registerAddress` 写入，按 `dataType / byteOrder / scaleFactor / valueOffset` 反向换算，16 位走单寄存器写、32 位走多寄存器写，只读、越界或未覆盖点位返回永久失败 ACK 并记录日志。
- **指令生命周期**：指令先落库 `device_command`（`SENT`）再发布 MQTT；平台 MQTT 回调只校验并放入有界队列，由单线程消费者按状态机用条件 SQL 原子更新；重试扫描先通过 `WHERE status='SENT' AND attempt=? AND next_retry_at<=?` 条件更新抢占并递增 `attempt`，再重发 MQTT，避免与 ACK 并发时重复重试或覆盖终态；升级 `SENT` 为 `TIMEOUT` 同样使用条件更新；`TIMEOUT` 后到达的 ACK 仍可收敛为实际结果并保留 `timeoutAt`。驱动侧由 `command-handler` 单线程有界队列执行写入，区分永久失败与可重试失败，成功及确定性永久失败结果按 `commandId` 缓存（默认 120s、上限 4096），重复投递直接回 ACK 不再写寄存器。
- **设备在线检测**：心跳 MQTT 回调只做校验并入有界队列，按设备合并仅保留最新心跳，由单独单线程消费者批量条件更新数据库，避免回调线程同步写库阻塞；更新 SQL 以 `enabled=1`、`offline_at <= 接收时间`、`last_heartbeat_at <= 接收时间` 为条件，配合 `idx_device_online_heartbeat`、`idx_device_collector_online` 索引，保证超时扫描、采集器离线、禁用与并发心跳之间不会用旧数据覆盖新状态；设备离线 `offline_at` 使用平台接收时间。
- **采集器状态与多实例**：`iot.collector.id` 与 MQTT `client-id` 解耦，启动时校验非空且匹配 `^[A-Za-z0-9_-]+$`；同一采集器只允许一个实例，多实例部署时各实例使用独立 `collectorId` 与 `clientId`。采集器 ONLINE 状态与遗嘱使用进程启动时固定的时间戳，避免 retained 消息乱序和僵尸状态；平台在 `collector_status` 表持久化最近接受的状态时间并丢弃更早时间戳的消息。
- **优雅停机**：驱动按“停止配置刷新 → 停止采集任务并等待 → 停止心跳（等待在途发送）→ 等待指令处理线程完成在途指令并发布 ACK（最多等待 `shutdown-join-timeout-ms`）→ 发布 retained `OFFLINE/SHUTDOWN` 并正常断开 MQTT → 关闭 Modbus 连接”的顺序停机；平台侧 MQTT 发布/订阅客户端、设备状态与指令 ACK 消费线程统一通过 `@PreDestroy` 释放，避免进程退出时连接悬挂。
- **认证与权限**：Token 为不透明 UUID 会话而非 JWT，服务端可通过 `user:tokens:{userId}` 反向索引一键注销某用户全部会话；Token 中不保存权限快照，用户权限按需从 `perm:user:{userId}` 缓存读取，缓存未命中才回源数据库（仅启用权限），角色 / 权限 / 用户变更时主动删除受影响缓存，避免权限变更后仍使用旧权限；缺少或无效 Token 返回 `401`，权限不足返回 `403`，Redis 故障返回 `503`，不泄露内部异常。
- **操作审计**：`@OperateLog` 切面在控制器方法前后采集信息，业务线程只组装 `AuditLogDTO` 并提交给 `ThreadPoolTaskExecutor`（核心 2 / 最大 8 / 队列 200，拒绝策略 CallerRunsPolicy，停机等待任务完成），由独立线程写入 `sys_operate_log`；`logId` 唯一索引保证重试幂等，写入异常只记日志不影响业务结果；请求参数与响应结果超长截断，避免大报文撑爆表。
- **MapStruct 对象转换**：审计日志 DTO→实体→响应、用户实体→用户响应通过 MapStruct 编译期生成映射实现（`maven-compiler-plugin` 配置 Lombok、lombok-mapstruct-binding、mapstruct-processor 注解处理器），实体不返回密码字段。
- **实时看板推送**：业务侧只发布领域事件（入库成功、`online` 翻转、指令状态变更），由 `@TransactionalEventListener(AFTER_COMMIT, fallbackExecution=true)` 桥接到推送服务，保证「事务提交后才推、回滚不推」，且无事务场景照常执行；推送服务序列化一次后按会话权限与订阅过滤，投递到独立线程池，队列满丢弃计数而不回压业务线程；单会话用 `ConcurrentWebSocketSessionDecorator` 限制发送耗时与缓冲字节，超限即断开慢客户端。鉴权在握手拦截器（query token）或首帧 auth 完成，`AuthFilter` 对握手路径放行，主题按既有 `data:view`/`device:view`/`command:query` 权限裁剪，不新增权限种子。

## 已知限制与后续规划

当前版本已支持多设备、多点位与多采集任务，但仍存在以下限制：

- **指令状态与查询范围**：`device_command` 仅保存每条指令的当前状态，不保留每次尝试的历史记录；已提供 `GET /api/commands` 分页列表（按设备/状态过滤）、`POST /api/commands/{commandId}/cancel`（仅 `SENT`）与 `POST /api/commands/{commandId}/retry`（新建指令，原记录保留）；指令查询权限 `command:query` 与下发/取消/重试 `control:execute` 分离；
- **指令可靠性边界**：离线策略默认 `lenient`（不 fail-fast、等 ACK 超时），可配 `strict` 快速拒绝；ACK 队列满时会丢弃 ACK（WARN 节流 + 累计丢弃计数），对应指令可能进入重试或 `TIMEOUT`，心跳队列与 ACK 队列相互独立、各自单线程消费；`device_command` 暂无归档清理策略；平台多实例部署时重试扫描依赖条件更新抢占，可能产生无效扫描；驱动幂等缓存仅进程内有效（默认 120s、上限 4096），驱动重启后同一 `commandId` 的重复投递不再去重（仍受平台最大尝试次数与 `expiresAt` 约束）；
- 安全模块为精简实现：仅有 Redis Token + 注解鉴权与 RBAC（无菜单 / 部门 / 数据权限、无公开注册，用户由管理员创建）；登录暂无验证码、失败次数限制与账号锁定；密码策略仅校验长度与两次输入一致；默认管理员 `admin` / `admin123` 为开发种子数据；生产部署需配合 HTTPS 并立即修改初始密码；
- 分页已覆盖设备 / 点位 / 任务 / 用户 / 角色 / 权限 / 审计日志全部列表接口（统一 `PageResult`），但仅支持 page/size，暂不支持按名称 / 状态等条件筛选；成功响应统一包裹为 `ApiResponse`、错误响应为 `ApiError`（驱动配置与文档端点除外）；
- 审计日志为异步落库、失败只告警（极端故障可能丢失个别日志），暂无归档清理策略；被权限拦截的 `403` 与登录失败不写审计；
- 设备在线/离线状态除 `device` 表最近快照外，`device_status_history` 记录每次 `online` 翻转（上线/离线）的历史，可分页查询；但无阈值告警与通知，也不记录 `reachable` 的中间变化（仅在线状态翻转时落一条）；采集器状态时间戳由驱动生成，跨主机部署时需保证驱动与平台时钟同步，否则可能误判迟到状态；
- 死信存储已抽象为 `DeadLetterStore` 接口（记录模型 `DeadLetterRecord` + 原因分类 `DeadLetterErrorType`），主实现 `MysqlDeadLetterStore` 写 `device_data_dead_letter`，写表失败降级 `JsonlDeadLetterStore`；已提供分页检索、单条/批量人工重放与人工放弃接口，但**无自动定时重放**（需人工触发），降级到 JSONL 的死信也**暂无自动导回工具**，需人工处理；死信表暂无归档清理策略；
- 入库语义为 at-least-once，但以 `(device_id, point_key, event_time)` 唯一索引实现幂等，MQTT 重投不会重复落库；`eventTime` 依赖驱动时钟，跨主机部署需保证驱动与平台时钟同步，且采集周期需大于时间精度（毫秒），同一设备点位同一毫秒内多次采集仍会合并为一条；
- 入库质量校验设备/点位存在性与启用状态，并校验 `value` 非空、非有限数（`NaN/Infinity`）；仍**未校验数值合理性/范围**（点位表无 min/max 元数据，若按 `dataType` 反算又与"入库为工程值"语义冲突，暂后置）；校验发生在接收时刻，已入队数据不会因随后禁用而回溯丢弃；
- 已补充控制指令链路集成测试（`202` 受理、MQTT 下发与 ACK、重试 / 超时 / 迟到 ACK、鉴权与参数边界）、死信重放集成测试（同键去重、重放成功 / 失败不新增死信行、额度耗尽熔断、终态不被复活、分页与权限）、实时看板 WebSocket 测试（真实 socket 握手鉴权 401/403、首帧 auth 与超时关闭、按设备/主题订阅过滤、三类消息端到端推送，以及会话过滤、背压与慢客户端断开、推送队列丢弃、回滚不推、停机清理等单元测试）与驱动指令单元测试；Spring 上下文测试已通过 Testcontainers 自包含运行；已配置 GitHub Actions CI 自动运行两模块测试，但仍缺少覆盖入库连接故障回队与批量降级的业务集成测试。
- **实时看板仅后端推送**：不含任何前端实现；推送为单实例进程内广播，平台多实例部署时各实例只推自己收到的数据，需客户端自行连接多实例或后续引入消息总线汇聚；断线期间的消息不补发（无离线消息队列），重连后需自行调用 REST 历史接口补齐；推送队列满或慢客户端超限时消息会被丢弃/断开，看板属尽力而为的实时视图，不作为数据完整性依据（以 `device_data` 为准）；

后续规划：

- [x] 连接参数外部化（`@ConfigurationProperties`，默认值与原有行为一致）
- [x] 入库失败降级：指数退避重试、逐条隔离与本地死信
- [x] 设备、点位与采集任务管理接口，支持多设备、多寄存器
- [x] 管理接口参数校验、事务与全局异常处理
- [x] 多设备 / 多点位控制指令路由：报文携带 `pointKey`，按 `writable` 点位地址与数据类型写入
- [x] 平台侧控制值范围校验：按点位数据类型与缩放/偏移换算同步拒绝非法值
- [x] 平台侧控制前覆盖校验：点位必须完整落在启用且参数有效的采集任务范围内
- [x] 入库质量检查：拦截未知/禁用设备与点位、主题报文设备号不一致的数据，拒绝数据不进入死信
- [x] 入库幂等去重：驱动上报 `eventTime`，`(device_id, point_key, event_time)` 唯一索引 + `ON DUPLICATE KEY UPDATE`，存量 NULL 回填（`sql/07_dedup_event_time.sql`）
- [x] 接口安全：Redis Token 登录会话、`@RequirePerm` 注解鉴权、RBAC 用户 / 角色 / 权限管理、BCrypt 密码存储
- [x] 操作审计：`@OperateLog` AOP + 异步线程池写入 MySQL，分页查询与 MapStruct 转换
- [x] 指令生命周期管理：设备 ACK、超时重试、执行状态查询、分页列表、取消与人工重试
- [x] 设备离线策略：可配置 `lenient`（等 ACK 超时）/ `strict`（离线快速拒绝）
- [x] 设备状态变更历史：`device_status_history` 记录 `online` 翻转并提供分页查询（`sql/08_device_status_history.sql`）
- [x] 设备在线 / 离线检测（心跳、MQTT 遗嘱消息）
- [x] 实时看板 WebSocket 后端推送：`/ws/dashboard` 下发实时数据、设备状态翻转与指令状态，支持订阅过滤、双鉴权与背压保护
- [ ] 看板前端（ECharts）与阈值告警
- [x] 死信数据重放与管理接口：MySQL 死信表 + JSONL 降级、分页检索、人工单条/批量重放与放弃、重放次数熔断防循环（`sql/09_dead_letter.sql`）
- [x] OpenAPI 3 接口文档（springdoc + Swagger UI，白名单可达）
- [x] API 契约冻结：统一成功响应 `ApiResponse` + 错误体 `ApiError`、全列表接口分页 `PageResult`、指令查询权限 `command:query` 拆分
- [ ] JWT 无状态鉴权（当前为 Redis Token 会话，可即时吊销，暂不替换）
- [x] Testcontainers 测试基础设施：MySQL / EMQX / Redis 容器化、测试配置隔离
- [x] GitHub Actions CI：push / PR 自动运行两模块测试
- [ ] 完整业务集成测试

## 说明

本项目为个人学习与实践项目，用于验证工业协议接入与物联网数据链路的核心设计。
