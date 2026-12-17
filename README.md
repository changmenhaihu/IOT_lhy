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
    CLIENT["HTTP 客户端"]

    SIM <-- "Modbus TCP<br/>保持寄存器读写" --> DRV
    DRV -. "每 30s 拉取 /api/collector/config" .-> PLAT
    DRV -- "发布 device/{deviceId}/data" --> MQ
    MQ -- "订阅 device/+/data" --> PLAT
    PLAT -- "发布 device/{deviceId}/cmd" --> MQ
    MQ -- "订阅 device/+/cmd" --> DRV
    PLAT -- "批量写入 / 配置快照查询" --> DB
    CLIENT -- "设备 / 点位 / 任务管理<br/>历史数据 / 控制指令" --> PLAT
```

### 数据流

1. **配置管理**：通过管理 API 维护设备、点位与采集任务，平台提供配置快照 `/api/collector/config`；
2. **采集**：`modbus-driver` 每 30 秒拉取一次快照，为每个采集任务独立调度，通过 Modbus TCP 读取任务范围，再按点位定义完成数据类型、字节序与缩放换算，发布到 `device/{deviceId}/data`（报文含 `deviceId`、`pointKey`、`value`）；
3. **入库**：`iot-platform` 订阅通配主题 `device/+/data`，校验报文与主题设备号一致、设备与点位存在且启用后放入内存队列，定时任务每 500ms 批量写入 MySQL（单批最多 100 条）；
4. **查询**：客户端通过 REST API 按设备、点位与时间范围查询历史数据；
5. **控制**：客户端调用点位控制接口，平台校验设备、点位启用且 `writable=true` 后，向 `device/{deviceId}/cmd` 发布 `{"pointKey":"value","value":888}`；驱动按 `deviceId + pointKey` 定位点位，完成数据类型、字节序与缩放反向换算后写入点位地址（16 位写单寄存器，32 位写连续寄存器）。

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 边缘驱动 | Java 17、Spring Boot 3.3.5、jlibmodbus 1.2.9.7、Eclipse Paho MQTT 1.2.5 |
| 平台后端 | Java 17、Spring Boot 3.3.5、Spring Web、MyBatis-Plus 3.5.9 |
| 消息中间件 | EMQX（MQTT Broker，QoS 1） |
| 存储 | MySQL 8.0 |
| 基础设施 | Docker Compose、Modbus 从站模拟器（oitc/modbus-server） |

## 功能特性

- Modbus TCP 保持寄存器采集与写入
- 多设备、多点位、多采集任务管理：设备 / 点位 / 任务 REST API，参数校验与级联删除
- 多设备 / 多点位控制：按 `deviceId + pointKey` 路由，校验 `writable`，支持 `UINT16 / INT16 / UINT32 / INT32 / FLOAT32`
- 配置热更新：驱动每 30s 拉取配置快照，自动新增、取消采集任务
- 数据订阅通配主题 `device/+/data`，报文携带 `pointKey`，支持多测点入库
- MQTT QoS 1 消息上报与指令下发，`cleanSession=false` 保留会话订阅
- 内存队列削峰 + 定时批量入库（500ms / 100 条）
- 统一错误响应：管理接口通过全局异常处理返回 `400 / 404 / 409 / 500` 与 `ApiError` 结构
- 入库失败降级：连接类故障指数退避重试，数据类故障逐条隔离，单条重试 3 次仍失败写入本地死信
- 有界队列：默认容量 10000，溢出时最旧数据转入死信，避免内存无限增长
- 入库质量检查：校验主题与报文 `deviceId` 一致、设备与点位存在且启用，未知或禁用设备/点位的数据在入队前丢弃并计数，不进入死信
- 历史数据查询：按设备、时间范围过滤，条数上限 500
- 半双工通道保护：`ReentrantLock` 保证采集与写入串行执行

## 项目结构

```text
iot-project/
├── docker-compose.yaml              # EMQX / MySQL / Modbus 模拟器
├── .env.example                     # 环境变量示例（复制为 .env 使用）
├── sql/schema.sql                   # 建库建表脚本
├── iot-platform/                    # 平台后端（Spring Boot Web）
│   ├── src/main/java/org/lhy/iotplatform/
│   │   ├── DataSubscriber.java              # MQTT 通配主题数据订阅入口（提取主题 deviceId）
│   │   ├── ingest/                          # 入库质量：设备点位注册表、报文校验、拒绝统计
│   │   ├── controller/
│   │   │   ├── DeviceController.java        # 设备管理
│   │   │   ├── DevicePointController.java   # 点位管理
│   │   │   ├── CollectionTaskController.java# 采集任务管理
│   │   │   ├── CollectorConfigController.java # 配置快照
│   │   │   ├── DeviceDataController.java    # 历史数据查询
│   │   │   └── ControlController.java       # 控制指令下发
│   │   ├── service/
│   │   │   ├── DeviceManagementService.java
│   │   │   ├── CollectorConfigService.java           # 配置快照组装
│   │   │   └── impl/
│   │   │       ├── DeviceManagementServiceImpl.java  # 管理业务与校验
│   │   │       ├── CollectorConfigServiceImpl.java
│   │   │       └── DeviceDataServiceImpl.java        # 队列缓冲 + 批量入库
│   │   ├── exception/
│   │   │   ├── ApiException.java            # 业务异常
│   │   │   └── GlobalExceptionHandler.java  # 统一错误响应
│   │   ├── dto/
│   │   │   ├── ApiError.java
│   │   │   ├── control/                     # 控制请求 / 响应 DTO
│   │   │   └── management/                  # 管理接口请求 DTO
│   │   ├── entity/                          # Device / DevicePoint / CollectionTask / DeviceData
│   │   └── mapper/                          # MyBatis-Plus Mapper
│   └── src/main/resources/
│       ├── application.example.yaml # 配置示例
│       └── application.yaml         # 本地配置（git 忽略）
└── modbus-driver/                   # 边缘采集驱动（Spring Boot）
    ├── src/main/resources/
    │   ├── application.example.yaml # 配置示例
    │   └── application.yaml         # 本地配置（git 忽略）
    └── src/main/java/org/lhy/modbusdriver/
        ├── collector/               # 配置加载、任务调度、设备连接、MQTT 网关、指令执行
        └── ModbusTest.java          # 手动读取寄存器的调试入口
```

## 快速开始

### 环境要求

- JDK 17+
- Maven 3.9+
- Docker 与 Docker Compose

### 1. 启动基础设施

复制环境变量示例，并按需修改数据库密码：

```bash
cp .env.example .env
```

`.env` 中的 `MYSQL_ROOT_PASSWORD` 会被 Docker Compose 用于初始化 MySQL。

启动 EMQX、MySQL 与 Modbus 模拟器：

```bash
docker compose up -d
```

| 服务 | 容器名 | 本机端口 | 说明 |
| --- | --- | --- | --- |
| EMQX | `my-emqx` | 1883 / 18083 | MQTT 服务 / 管理控制台 |
| MySQL | `my-mysql` | 3307 | 数据库（映射自容器 3306） |
| Modbus 模拟器 | `my-modbus-sim` | 1502 | Modbus TCP 从站（映射自容器 5020） |

MySQL 数据保存在 Compose 命名卷 `iot-project_mysql-data` 中，`docker compose down` 不会删除数据；如需连同数据一起清理，使用 `docker compose down -v`。

EMQX 管理控制台地址为 <http://localhost:18083>，默认账号 `admin` / `public`。

### 2. 初始化数据库

初始化脚本位于 `sql/schema.sql`，使用 `CREATE DATABASE IF NOT EXISTS` 与 `CREATE TABLE IF NOT EXISTS`，可重复执行，不会影响已有数据。

```bash
# Git Bash / macOS / Linux
docker exec -i my-mysql mysql -uroot -p123456 < sql/schema.sql
```

```powershell
# PowerShell
Get-Content ./sql/schema.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
```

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

示例配置还包含 `iot` 节点，用于覆盖 MQTT 连接参数、入库策略（Broker 地址、主题、客户端 ID、批量大小、重试退避、队列容量、死信目录等）与入库质量参数（`iot.ingest.quality`：注册表刷新间隔、未命中负缓存 TTL、汇总日志间隔）。所有参数均提供了与原硬编码值一致的默认值，本地 `application.yaml` 不写这些配置也可以正常启动。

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

```bash
# 查看设备与采集配置
curl "http://localhost:8080/api/devices"
curl "http://localhost:8080/api/collector/config"

# 查询 sim-01 最近 10 条数据
curl "http://localhost:8080/api/devices/sim-01/data?limit=10"

# 下发控制指令，将 sim-01 的 value 点位写为 888（点位需 writable=true）
curl -X POST "http://localhost:8080/api/devices/sim-01/points/value/control" \
  -H "Content-Type: application/json" \
  -d '{"value":888}'
```

新库由 `sql/02_device_task.sql` 初始化时 `sim-01/value` 已设为可写；已有旧库如仍为只读，可通过 `PUT /api/devices/sim-01/points/value` 将 `writable` 设为 `true`。

等待约 5 秒后再次查询，`metricValue` 应变为 `888`。也可以在 EMQX 控制台的 WebSocket 客户端中订阅 `device/sim-01/data` 观察实时报文，报文中包含 `deviceId`、`pointKey` 与 `value`。

### 6. 运行测试

```bash
cd iot-platform
mvn test

cd modbus-driver
mvn test
```

- 纯单元测试（JUnit/Mockito）不依赖外部环境；
- Spring 上下文测试使用 Testcontainers（`mysql:8.0`、`emqx/emqx:6.3.3`）自动拉起临时容器并在随机端口运行，`iot-platform` 使用仓库根目录 `sql/` 脚本初始化测试库；只需本机 Docker 可用，无需先启动 Compose 基础设施；
- 测试使用 `test` profile（`src/test/resources/application-test.yaml`），数据源与 MQTT 地址由容器动态注入，不依赖本地 `application.yaml`；驱动测试通过测试内本地 HTTP 桩服务返回空采集配置，不会访问本机 `8080`；
- 测试容器与 Compose 的 `3307/1883` 端口、`iot-project_mysql-data` 数据卷相互独立，测试结束后由 Testcontainers Ryuk 自动清理；
- 只跑不依赖 Docker 的单元测试时可显式指定类，例如 `mvn -q -Dtest=IngestMessageValidatorTest test`。

## API 说明

管理接口成功时直接返回实体 JSON（不额外包裹 `code/message/data`）；失败时由全局异常处理统一返回 `ApiError`。

### 设备管理

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/devices` | 设备列表 |
| POST | `/api/devices` | 新建设备，返回 `201` |
| GET | `/api/devices/{deviceId}` | 查询单个设备 |
| PUT | `/api/devices/{deviceId}` | 更新设备，`deviceId` 不可修改 |
| DELETE | `/api/devices/{deviceId}?cascade=false` | 存在点位或任务时返回 `409`；`cascade=true` 时事务级联删除，返回 `204` |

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
| POST | `/api/devices/{deviceId}/points/{pointKey}/control` | JSON 请求体：`{"value": 888}`，`value` 必填、支持小数 | 校验设备与点位启用、`writable=true`、点位被启用任务覆盖及控制值范围/缩放换算后，向 `device/{deviceId}/cmd` 发布 `{"pointKey":"...","value":...}` |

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

管理接口常见状态码：`400` 参数校验失败或请求体格式错误、`404` 资源不存在、`409` 唯一键冲突或存在子资源、`500` 未预期异常。

控制接口返回示例与状态码：

```json
{
  "deviceId": "sim-01",
  "pointKey": "value",
  "value": 888,
  "topic": "device/sim-01/cmd"
}
```

- `400`：请求体缺失或 `value` 为空，或控制值按点位 `scaleFactor / valueOffset` 换算后不是整数、超出点位数据类型范围（`UINT16 / INT16 / UINT32 / INT32 / FLOAT32`）；`404`：设备或点位不存在；`409`：设备 / 点位已禁用、点位 `writable=false`、点位未被启用的采集任务覆盖或点位配置异常；`503`：MQTT 发布端未连接或发布失败。
- 平台侧在发布 MQTT 前先校验点位是否被启用的采集任务完整覆盖（与驱动任务范围规则一致），并校验控制值范围与缩放换算，合法值才会下发；驱动侧会再次校验点位可写、数据类型范围与缩放换算。接口返回成功只代表指令已发布到 MQTT，当前暂无执行 ACK。

## MQTT 主题约定

| 主题 | 方向 | Payload 示例 |
| --- | --- | --- |
| `device/{deviceId}/data` | 驱动 → 平台 | `{"deviceId":"sim-01","pointKey":"value","value":888}` |
| `device/{deviceId}/cmd` | 平台 → 驱动 | `{"pointKey":"value","value":888}` |

平台订阅 `device/+/data`，每个报文按 `deviceId + pointKey` 入库；驱动订阅 `device/+/cmd`，按主题中的设备 ID 与报文 `pointKey` 定位点位并执行写入。

入库校验规则（在 `onMessage` 入队前执行）：

- 报文必须是合法 JSON（`null`、空串、语法错误均拒绝），`deviceId` 非空，且与主题 `device/{deviceId}/data` 中的设备号一致；`pointKey` 缺失或空白时沿用兼容规则回落为 `value`；
- 设备必须存在且启用，点位必须存在于该设备下且启用；主题/报文设备号不一致、未知设备、未知点位、禁用设备、禁用点位分别对应拒绝原因 `DEVICE_MISMATCH`、`UNKNOWN_DEVICE`、`UNKNOWN_POINT`、`DEVICE_DISABLED`、`POINT_DISABLED`，另有 `INVALID_JSON`、`INVALID_DEVICE_ID`、`REGISTRY_UNAVAILABLE`；
- 被拒绝的数据在入队前丢弃，不写 `device_data`、不占用队列、不进入死信文件；日志按 `reason + deviceId + pointKey` 60 秒节流输出 WARN，并每 60 秒输出一次接收/拒绝汇总；
- 判定基于内存注册表快照（启动加载 + 默认每 30 秒刷新 + 管理接口增删改提交后立即刷新），正常报文不查询数据库；快照未命中时回源数据库一次，无效结果进入默认 5 秒的短 TTL 负缓存，回源失败按 `REGISTRY_UNAVAILABLE` 拒绝；
- 校验只发生在接收时刻，已入队的数据不会因之后禁用点位而回溯丢弃；删除设备或点位不会删除历史数据。

## 设计要点

- **削峰填谷**：MQTT 回调只做解析与入队，`ConcurrentLinkedQueue` 缓冲突发数据，`@Scheduled` 定时批量落库，配合 JDBC `rewriteBatchedStatements=true` 降低数据库写入压力。
- **半双工保护**：Modbus 总线在同一时刻只允许一个请求，采集线程与指令回调共用 `ReentrantLock`，避免读写交错导致响应错乱。
- **消息可靠性**：数据上报与控制指令均使用 QoS 1，订阅端 `cleanSession=false`，Broker 与客户端重连后可恢复订阅关系（at-least-once 语义）。
- **入库可靠性**：批量插入由 `TransactionTemplate` 保证原子性；连接类异常整批回队并按 1s→30s 指数退避重试，期间不访问数据库；数据类异常降级为逐条写入，单条重试 3 次后写入 `data/dead-letter/yyyy-MM-dd.jsonl` 死信文件，避免脏数据阻塞流水线。
- **入库质量检查**：MQTT 回调线程只读取不可变内存快照，不逐条查库；设备或点位变更在管理事务提交后触发快照刷新，变更立即生效。质量拒绝与持久化失败严格分离：未知/禁用数据属于契约违规，直接丢弃并计入质量统计；死信仅用于“数据合法但落库失败、可重放”的场景。
- **配置驱动采集**：平台以数据库为准生成配置快照；驱动定时轮询并按版本号热更新任务，新增设备或任务无需重启驱动。
- **管理一致性**：设备、点位、任务的创建/更新/删除均使用事务；唯一键冲突返回 `409`，删除设备默认保护子资源，`cascade=true` 时才级联清理。
- **点位级控制**：配置快照携带 `writable`，变更会触发热更新；平台在发布前校验点位被启用且参数有效的采集任务完整覆盖，并按 `dataType / scaleFactor / valueOffset` 同步校验控制值范围与缩放换算，非法值直接返回 `400/409`；驱动按点位 `registerAddress` 写入，按 `dataType / byteOrder / scaleFactor / valueOffset` 反向换算，16 位走单寄存器写、32 位走多寄存器写，只读、越界或未覆盖点位拒绝执行并记录日志。
- **优雅停机**：平台侧 MQTT 发布/订阅客户端与驱动侧 MQTT、Modbus 连接及采集线程统一通过 `@PreDestroy` 释放，避免进程退出时连接悬挂。

## 已知限制与后续规划

当前版本已支持多设备、多点位与多采集任务，但仍存在以下限制：

- **指令无执行回执**：控制接口返回成功只代表已发布到 MQTT；驱动配置尚未刷新、驱动通道忙或驱动侧最终校验失败时仍只在驱动日志中体现，暂无 ACK、超时重试与执行状态查询；
- 管理接口暂无鉴权、分页与审计；成功响应未统一包裹，仅错误响应使用 `ApiError`；
- 未实现在线状态与告警；
- 死信暂存为本地 JSONL 文件（`data/dead-letter/`），暂无自动重放与死信管理接口；
- 入库语义为 at-least-once，MQTT 重投时可能产生重复数据；
- 入库质量仅校验设备/点位存在性与启用状态，未校验 `value` 缺失、非有限数（`NaN/Infinity`）或数值合理性；校验发生在接收时刻，已入队数据不会因随后禁用而回溯丢弃；
- 已有控制校验与入库质量单元测试，Spring 上下文测试已通过 Testcontainers 自包含运行；已配置 GitHub Actions CI 自动运行两模块测试，但仍缺少覆盖入库回退/死信、控制指令链路等场景的业务集成测试。

后续规划：

- [x] 连接参数外部化（`@ConfigurationProperties`，默认值与原有行为一致）
- [x] 入库失败降级：指数退避重试、逐条隔离与本地死信
- [x] 设备、点位与采集任务管理接口，支持多设备、多寄存器
- [x] 管理接口参数校验、事务与全局异常处理
- [x] 多设备 / 多点位控制指令路由：报文携带 `pointKey`，按 `writable` 点位地址与数据类型写入
- [x] 平台侧控制值范围校验：按点位数据类型与缩放/偏移换算同步拒绝非法值
- [x] 平台侧控制前覆盖校验：点位必须完整落在启用且参数有效的采集任务范围内
- [x] 入库质量检查：拦截未知/禁用设备与点位、主题报文设备号不一致的数据，拒绝数据不进入死信
- [ ] 指令生命周期管理：设备 ACK、超时重试、执行状态查询
- [ ] 设备在线 / 离线检测（心跳、MQTT 遗嘱消息）
- [ ] 实时数据看板（WebSocket + ECharts）与阈值告警
- [ ] 死信数据重放与管理接口
- [ ] OpenAPI 接口文档、JWT 鉴权
- [x] Testcontainers 测试基础设施：MySQL / EMQX 容器化、测试配置隔离
- [x] GitHub Actions CI：push / PR 自动运行两模块测试
- [ ] 完整业务集成测试

## 说明

本项目为个人学习与实践项目，用于验证工业协议接入与物联网数据链路的核心设计。
