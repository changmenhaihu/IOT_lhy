# 工业物联网数据采集与控制平台（IOT_lhy）

一个基于 Spring Boot 3 的轻量级工业物联网实践项目，打通 **Modbus 设备采集 → MQTT 消息传输 → 批量入库 → 历史查询 → 远程控制** 的完整链路，并附带 Docker Compose 基础设施与 Modbus 从站模拟器，可直接在本地复现。

## 系统架构

```mermaid
flowchart LR
    SIM["Modbus 从站模拟器<br/>oitc/modbus-server · 1502"]
    DRV["modbus-driver<br/>定时采集 / 指令执行"]
    MQ[("EMQX<br/>MQTT Broker · 1883")]
    PLAT["iot-platform<br/>数据订阅 / 批量入库 / REST API"]
    DB[("MySQL 8.0<br/>iot_platform · 3307")]
    CLIENT["HTTP 客户端"]

    SIM <-- "Modbus TCP<br/>保持寄存器读写" --> DRV
    DRV -- "发布 device/sim-01/data" --> MQ
    MQ -- "订阅数据主题" --> PLAT
    PLAT -- "发布 device/sim-01/cmd" --> MQ
    MQ -- "订阅控制主题" --> DRV
    PLAT -- "MyBatis-Plus 批量写入" --> DB
    CLIENT -- "GET 历史数据 / POST 控制指令" --> PLAT
```

### 数据流

1. **采集**：`modbus-driver` 每 5 秒通过 Modbus TCP 读取从站 `1` 起始地址 `0` 的保持寄存器，封装为 JSON 发布到 MQTT 主题 `device/sim-01/data`；
2. **入库**：`iot-platform` 订阅数据主题，将报文解析后放入内存队列，定时任务每 500ms 批量写入 MySQL（单批最多 100 条）；
3. **查询**：客户端通过 REST API 按设备与时间范围查询历史数据；
4. **控制**：客户端调用控制接口，平台将指令发布到 `device/sim-01/cmd`，驱动收到后写入 Modbus 寄存器；下一轮采集即可读到新值，形成反向控制闭环。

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
- MQTT QoS 1 消息上报与指令下发，`cleanSession=false` 保留会话订阅
- 内存队列削峰 + 定时批量入库（500ms / 100 条）
- 入库失败降级：连接类故障指数退避重试，数据类故障逐条隔离，单条重试 3 次仍失败写入本地死信
- 有界队列：默认容量 10000，溢出时最旧数据转入死信，避免内存无限增长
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
│   │   ├── DataSubscriber.java              # MQTT 数据订阅入口
│   │   ├── controller/
│   │   │   ├── DeviceDataController.java    # 历史数据查询接口
│   │   │   └── ControlController.java       # 控制指令下发接口
│   │   ├── service/impl/DeviceDataServiceImpl.java  # 队列缓冲 + 批量入库
│   │   ├── mapper/DeviceDataMapper.java
│   │   ├── entity/DeviceData.java
│   │   └── dto/DeviceDataDto.java
│   └── src/main/resources/
│       ├── application.example.yaml # 配置示例
│       └── application.yaml         # 本地配置（git 忽略）
└── modbus-driver/                   # 边缘采集驱动（Spring Boot）
    ├── src/main/resources/
    │   ├── application.example.yaml # 配置示例
    │   └── application.yaml         # 本地配置（git 忽略）
    └── src/main/java/org/lhy/modbusdriver/
        ├── ModbusCollector.java     # Modbus 采集 + 控制指令执行
        └── ModbusTest.java          # 手动读取寄存器的调试入口
```

## 快速开始

### 环境要求

- JDK 17+
- Maven 3.9+（或使用各模块自带的 Maven Wrapper）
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

示例配置还包含 `iot` 节点，用于覆盖 MQTT 连接参数与入库策略（Broker 地址、主题、客户端 ID、批量大小、重试退避、队列容量、死信目录等）。所有参数均提供了与原硬编码值一致的默认值，本地 `application.yaml` 不写这些配置也可以正常启动。

### 4. 启动应用

```bash
# 终端 1：边缘驱动（需确保 Modbus 模拟器已启动）
cd modbus-driver
./mvnw spring-boot:run

# 终端 2：平台后端
cd iot-platform
./mvnw spring-boot:run
```

Windows 下可使用 `mvnw.cmd spring-boot:run`，或直接使用本机 Maven：`mvn spring-boot:run`。

### 5. 验证链路

```bash
# 查询 sim-01 最近 10 条数据
curl "http://localhost:8080/api/devices/sim-01/data?limit=10"

# 下发控制指令，将寄存器 0 写为 888
curl -X POST "http://localhost:8080/api/control?value=888"
```

等待约 5 秒后再次查询，`metricValue` 应变为 `888`。也可以在 EMQX 控制台的 WebSocket 客户端中订阅 `device/sim-01/data` 观察实时报文。

## API 说明

| 方法 | 路径 | 参数 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/devices/{deviceId}/data` | `from`、`to`：ISO-8601 时间（可选）；`limit`：返回条数，默认 100，最大 500 | 按接收时间倒序返回历史数据 |
| POST | `/api/control` | `value`：整数（必填） | 向 `device/sim-01/cmd` 发布控制指令 |

带时间范围的查询示例：

```bash
curl "http://localhost:8080/api/devices/sim-01/data?from=2026-12-05T00:00:00Z&to=2026-12-05T23:59:59Z&limit=100"
```

响应示例：

```json
[
  {
    "id": 1,
    "deviceId": "sim-01",
    "metricValue": 888.0,
    "receivedAt": "2026-12-05T10:00:00"
  }
]
```

## MQTT 主题约定

| 主题 | 方向 | Payload 示例 |
| --- | --- | --- |
| `device/sim-01/data` | 驱动 → 平台 | `{"deviceId":"sim-01","value":888}` |
| `device/sim-01/cmd` | 平台 → 驱动 | `888` |

## 设计要点

- **削峰填谷**：MQTT 回调只做解析与入队，`ConcurrentLinkedQueue` 缓冲突发数据，`@Scheduled` 定时批量落库，配合 JDBC `rewriteBatchedStatements=true` 降低数据库写入压力。
- **半双工保护**：Modbus 总线在同一时刻只允许一个请求，采集线程与指令回调共用 `ReentrantLock`，避免读写交错导致响应错乱。
- **消息可靠性**：数据上报与控制指令均使用 QoS 1，订阅端 `cleanSession=false`，Broker 与客户端重连后可恢复订阅关系（at-least-once 语义）。
- **入库可靠性**：批量插入由 `TransactionTemplate` 保证原子性；连接类异常整批回队并按 1s→30s 指数退避重试，期间不访问数据库；数据类异常降级为逐条写入，单条重试 3 次后写入 `data/dead-letter/yyyy-MM-dd.jsonl` 死信文件，避免脏数据阻塞流水线。
- **优雅停机**：平台侧 MQTT 发布/订阅客户端与驱动侧 MQTT、Modbus 连接及采集线程统一通过 `@PreDestroy` 释放，避免进程退出时连接悬挂。

## 已知限制与后续规划

当前版本定位为可运行的最小闭环，尚存在以下限制：

- **单设备单指标**：设备编号、从站 ID、寄存器地址、MQTT 地址与主题均已支持配置，但采集任务本身仍只支持一个设备与一个指标；
- 未实现设备管理、在线状态、指令 ACK 与重试、告警与鉴权；
- 死信暂存为本地 JSONL 文件（`data/dead-letter/`），暂无自动重放与死信管理接口；
- 入库语义为 at-least-once，MQTT 重投时可能产生重复数据；
- 仅包含上下文加载测试，缺少业务单元测试与集成测试。

后续规划：

- [x] 连接参数外部化（`@ConfigurationProperties`，默认值与原有行为一致）
- [x] 入库失败降级：指数退避重试、逐条隔离与本地死信
- [ ] 设备与采集任务管理，支持多设备、多寄存器
- [ ] 指令生命周期管理：设备 ACK、超时重试、执行状态查询
- [ ] 设备在线 / 离线检测（心跳、MQTT 遗嘱消息）
- [ ] 实时数据看板（WebSocket + ECharts）与阈值告警
- [ ] 死信数据重放与管理接口
- [ ] OpenAPI 接口文档、JWT 鉴权、统一异常处理
- [ ] 单元测试与 Testcontainers 集成测试、GitHub Actions CI

## 说明

本项目为个人学习与实践项目，用于验证工业协议接入与物联网数据链路的核心设计。
