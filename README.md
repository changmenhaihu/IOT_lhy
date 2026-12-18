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
    DRV -- "发布 device/{deviceId}/data" --> MQ
    MQ -- "订阅 device/+/data" --> PLAT
    PLAT -- "发布 device/{deviceId}/cmd" --> MQ
    MQ -- "订阅 device/+/cmd" --> DRV
    PLAT -- "批量写入 / 配置快照 / RBAC / 审计日志" --> DB
    PLAT -- "Token 会话 / 权限缓存" --> REDIS
    CLIENT -- "登录获取 Token<br/>设备 / 点位 / 任务管理<br/>历史数据 / 控制指令" --> PLAT
```

### 数据流

1. **配置管理**：通过管理 API 维护设备、点位与采集任务，平台提供配置快照 `/api/collector/config`；
2. **采集**：`modbus-driver` 每 30 秒拉取一次快照，为每个采集任务独立调度，通过 Modbus TCP 读取任务范围，再按点位定义完成数据类型、字节序与缩放换算，发布到 `device/{deviceId}/data`（报文含 `deviceId`、`pointKey`、`value`）；
3. **入库**：`iot-platform` 订阅通配主题 `device/+/data`，校验报文与主题设备号一致、设备与点位存在且启用后放入内存队列，定时任务每 500ms 批量写入 MySQL（单批最多 100 条）；
4. **查询**：客户端通过 REST API 按设备、点位与时间范围查询历史数据；
5. **控制**：客户端调用点位控制接口，平台校验设备、点位启用且 `writable=true` 后，向 `device/{deviceId}/cmd` 发布 `{"pointKey":"value","value":888}`；驱动按 `deviceId + pointKey` 定位点位，完成数据类型、字节序与缩放反向换算后写入点位地址（16 位写单寄存器，32 位写连续寄存器）。
6. **安全与审计**：除登录接口与驱动拉取的配置快照外，请求需先在 `Authorization: Bearer <token>` 中携带登录 Token；平台基于 Redis 校验会话、按 `@RequirePerm` 注解校验权限，并对关键写操作异步记录操作审计日志（操作人、模块、动作、参数、结果、耗时与失败原因）。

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
- 配置热更新：驱动每 30s 拉取配置快照，自动新增、取消采集任务
- 数据订阅通配主题 `device/+/data`，报文携带 `pointKey`，支持多测点入库
- MQTT QoS 1 消息上报与指令下发，`cleanSession=false` 保留会话订阅
- 内存队列削峰 + 定时批量入库（500ms / 100 条）
- 统一错误响应：管理接口通过全局异常处理返回 `400 / 401 / 403 / 404 / 409 / 500 / 503` 与 `ApiError` 结构
- 认证与会话：`POST /api/auth/login` 签发 Redis 不透明 Token（滑动过期，默认 7200s），支持登出、修改密码与当前用户信息查询；`/api/collector/config` 与登录接口为白名单
- RBAC 权限控制：用户 / 角色 / 权限管理与绑定关系维护，BCrypt 密码存储，`@RequirePerm` 注解 + 拦截器校验权限；用户权限缓存 1800s，角色、权限或用户变更后主动失效
- 操作审计：`@OperateLog` AOP 采集操作人、模块、动作、请求参数、响应结果、耗时与异常信息，经有界异步线程池写入 `sys_operate_log`（失败操作同样记录），支持分页筛选查询
- 入库失败降级：连接类故障指数退避重试，数据类故障逐条隔离，单条重试 3 次仍失败写入本地死信
- 有界队列：默认容量 10000，溢出时最旧数据转入死信，避免内存无限增长
- 入库质量检查：校验主题与报文 `deviceId` 一致、设备与点位存在且启用，未知或禁用设备/点位的数据在入队前丢弃并计数，不进入死信
- 历史数据查询：按设备、时间范围过滤，条数上限 500
- 半双工通道保护：`ReentrantLock` 保证采集与写入串行执行

## 项目结构

```text
iot-project/
├── docker-compose.yaml              # EMQX / MySQL / Redis / Modbus 模拟器
├── .env.example                     # 环境变量示例（复制为 .env 使用）
├── sql/
│   ├── schema.sql                   # 建库与 device_data 表
│   ├── 02_device_task.sql           # 设备 / 点位 / 采集任务表与 sim-01 示例数据
│   └── 03_security.sql              # 用户 / 角色 / 权限 / 关联表 / 操作审计表与初始数据
├── iot-platform/                    # 平台后端（Spring Boot Web）
│   ├── src/main/java/org/lhy/iotplatform/
│   │   ├── DataSubscriber.java              # MQTT 通配主题数据订阅入口（提取主题 deviceId）
│   │   ├── ingest/                          # 入库质量：设备点位注册表、报文校验、拒绝统计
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
│   │   │   └── ControlController.java       # 控制指令下发
│   │   ├── service/
│   │   │   ├── DeviceManagementService.java
│   │   │   ├── CollectorConfigService.java           # 配置快照组装
│   │   │   ├── AuthService.java / RbacAdminService.java / AuditLogService.java
│   │   │   └── impl/
│   │   │       ├── DeviceManagementServiceImpl.java  # 管理业务与校验
│   │   │       ├── CollectorConfigServiceImpl.java
│   │   │       ├── DeviceDataServiceImpl.java        # 队列缓冲 + 批量入库
│   │   │       ├── AuthServiceImpl.java / RbacAdminServiceImpl.java / AuditLogServiceImpl.java
│   │   ├── config/                          # MQTT 配置、异步审计线程池、MyBatis-Plus 分页插件
│   │   ├── exception/
│   │   │   ├── ApiException.java            # 业务异常
│   │   │   └── GlobalExceptionHandler.java  # 统一错误响应
│   │   ├── dto/
│   │   │   ├── ApiError.java
│   │   │   ├── control/                     # 控制请求 / 响应 DTO
│   │   │   ├── management/                  # 管理接口请求 DTO
│   │   │   └── security/                    # 登录 / 用户 / 角色 / 权限 / 审计 DTO
│   │   ├── entity/                          # Device / DevicePoint / CollectionTask / DeviceData / Sys*
│   │   └── mapper/                          # MyBatis-Plus Mapper（Device* / Sys*）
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
- `sql/03_security.sql`：`sys_user`、`sys_role`、`sys_permission`、`sys_user_role`、`sys_role_permission`、`sys_operate_log` 表，以及内置角色 `admin`（全部 29 项权限）、`operator`（`device:view`、`point:view`、`task:view`、`data:view`、`control:execute`）与初始管理员账号 `admin` / `admin123`。

```bash
# Git Bash / macOS / Linux
for f in sql/schema.sql sql/02_device_task.sql sql/03_security.sql; do
  docker exec -i my-mysql mysql -uroot -p123456 < "$f"
done
```

```powershell
# PowerShell
Get-Content ./sql/schema.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/02_device_task.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
Get-Content ./sql/03_security.sql -Raw | docker exec -i my-mysql mysql -uroot -p123456
```

已有旧库升级到安全模块时，只需额外执行 `sql/03_security.sql`：

```bash
docker exec -i my-mysql mysql -uroot -p123456 < sql/03_security.sql
```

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

示例配置还包含 `iot` 节点，用于覆盖 MQTT 连接参数、入库策略（Broker 地址、主题、客户端 ID、批量大小、重试退避、队列容量、死信目录等）、入库质量参数（`iot.ingest.quality`：注册表刷新间隔、未命中负缓存 TTL、汇总日志间隔）、安全参数（`iot.security`：Token 滑动过期 `token-ttl-seconds` 默认 7200、权限缓存 `perm-cache-ttl-seconds` 默认 1800）与审计线程池参数（`iot.audit`：`core-size` 默认 2、`max-size` 默认 8、`queue-capacity` 默认 200，队列满时由调用线程执行）。

安全模块新增 Redis 连接配置：

```yaml
spring:
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6380}   # 对应 Compose 中 my-redis 的 6380 端口
```

> 已有的本地 `application.yaml` 如果还没有 `spring.data.redis` 配置，请按上方补上 `port: 6380`（或使用本机 6379 上的 Redis 时显式写 `port: 6379`）；Spring Boot 未配置时默认连接 `localhost:6379`。其余参数未配置时使用默认值，不写也可正常启动。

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
curl -X POST "http://localhost:8080/api/devices/sim-01/points/value/control" \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"value":888}'

# 5) 查询操作审计日志（需要 log:view 权限）
curl -H "Authorization: Bearer <token>" "http://localhost:8080/api/audit/logs?page=1&size=10"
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
- Spring 上下文测试使用 Testcontainers（`mysql:8.0`、`emqx/emqx:6.3.3`、`redis:7`）自动拉起临时容器并在随机端口运行，`iot-platform` 使用仓库根目录 `sql/` 下全部脚本（含 `03_security.sql`）初始化测试库；只需本机 Docker 可用，无需先启动 Compose 基础设施，首次运行需拉取对应镜像；
- 测试使用 `test` profile（`src/test/resources/application-test.yaml`），数据源、MQTT 与 Redis 地址由容器动态注入，不依赖本地 `application.yaml`；驱动测试通过测试内本地 HTTP 桩服务返回空采集配置，不会访问本机 `8080`；
- `SecurityIntegrationTest` 覆盖：白名单与 401 响应结构、登录 / 当前用户 / 登出、`operator` 角色只读与 403、修改密码后旧 Token 失效、写操作成功与失败审计日志异步落库及分页查询、RBAC 增删改与权限缓存主动失效；
- 测试容器与 Compose 的 `3307/1883` 端口、`iot-project_mysql-data` 数据卷相互独立，测试结束后由 Testcontainers Ryuk 自动清理；
- 只跑不依赖 Docker 的单元测试时可显式指定类，例如 `mvn -q -Dtest=IngestMessageValidatorTest test`。

## API 说明

管理接口成功时直接返回实体 JSON（不额外包裹 `code/message/data`）；失败时由全局异常处理统一返回 `ApiError`。

认证方式：除白名单 `POST /api/auth/login` 与 `GET /api/collector/config` 外，所有接口需携带请求头 `Authorization: Bearer <token>`（也兼容直接传 token）。未携带或 Token 失效返回 `401`，权限不足返回 `403`，Redis 不可用返回 `503`，响应体仍为 `ApiError`。Token 为随机不透明字符串，服务端在 Redis 中保存会话（`token:{token}`），滑动续期 7200s；登出、修改密码、禁用或删除用户时对应 Token 立即失效。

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
| `GET /api/audit/logs` | `log:view` |
| `GET /api/collector/config`、`POST /api/auth/login` | 白名单，无需 Token |

内置角色：`admin`（超级管理员）拥有全部 29 项权限；`operator`（操作员）拥有 `device:view`、`point:view`、`task:view`、`data:view`、`control:execute`，可查看设备 / 点位 / 任务 / 历史数据并下发控制指令，不能执行任何增删改与安全、审计查询。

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

管理接口常见状态码：`400` 参数校验失败或请求体格式错误、`401` 未登录或 Token 失效、`403` 权限不足或账号被禁用、`404` 资源不存在、`409` 唯一键冲突或存在子资源、`500` 未预期异常、`503` 认证服务（Redis）不可用。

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
- **认证与权限**：Token 为不透明 UUID 会话而非 JWT，服务端可通过 `user:tokens:{userId}` 反向索引一键注销某用户全部会话；Token 中不保存权限快照，用户权限按需从 `perm:user:{userId}` 缓存读取，缓存未命中才回源数据库（仅启用权限），角色 / 权限 / 用户变更时主动删除受影响缓存，避免权限变更后仍使用旧权限；缺少或无效 Token 返回 `401`，权限不足返回 `403`，Redis 故障返回 `503`，不泄露内部异常。
- **操作审计**：`@OperateLog` 切面在控制器方法前后采集信息，业务线程只组装 `AuditLogDTO` 并提交给 `ThreadPoolTaskExecutor`（核心 2 / 最大 8 / 队列 200，拒绝策略 CallerRunsPolicy，停机等待任务完成），由独立线程写入 `sys_operate_log`；`logId` 唯一索引保证重试幂等，写入异常只记日志不影响业务结果；请求参数与响应结果超长截断，避免大报文撑爆表。
- **MapStruct 对象转换**：审计日志 DTO→实体→响应、用户实体→用户响应通过 MapStruct 编译期生成映射实现（`maven-compiler-plugin` 配置 Lombok、lombok-mapstruct-binding、mapstruct-processor 注解处理器），实体不返回密码字段。

## 已知限制与后续规划

当前版本已支持多设备、多点位与多采集任务，但仍存在以下限制：

- **指令无执行回执**：控制接口返回成功只代表已发布到 MQTT；驱动配置尚未刷新、驱动通道忙或驱动侧最终校验失败时仍只在驱动日志中体现，暂无 ACK、超时重试与执行状态查询；
- 安全模块为精简实现：仅有 Redis Token + 注解鉴权与 RBAC（无菜单 / 部门 / 数据权限、无公开注册，用户由管理员创建）；登录暂无验证码、失败次数限制与账号锁定；密码策略仅校验长度与两次输入一致；默认管理员 `admin` / `admin123` 为开发种子数据；生产部署需配合 HTTPS 并立即修改初始密码；
- 分页目前仅覆盖审计日志查询，设备 / 点位 / 任务与用户 / 角色 / 权限列表仍为全量返回；成功响应未统一包裹，仅错误响应使用 `ApiError`；
- 审计日志为异步落库、失败只告警（极端故障可能丢失个别日志），暂无归档清理策略；被权限拦截的 `403` 与登录失败不写审计；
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
- [x] 接口安全：Redis Token 登录会话、`@RequirePerm` 注解鉴权、RBAC 用户 / 角色 / 权限管理、BCrypt 密码存储
- [x] 操作审计：`@OperateLog` AOP + 异步线程池写入 MySQL，分页查询与 MapStruct 转换
- [ ] 指令生命周期管理：设备 ACK、超时重试、执行状态查询
- [ ] 设备在线 / 离线检测（心跳、MQTT 遗嘱消息）
- [ ] 实时数据看板（WebSocket + ECharts）与阈值告警
- [ ] 死信数据重放与管理接口
- [ ] OpenAPI 接口文档、JWT 无状态鉴权（当前为 Redis Token 会话）
- [x] Testcontainers 测试基础设施：MySQL / EMQX / Redis 容器化、测试配置隔离
- [x] GitHub Actions CI：push / PR 自动运行两模块测试
- [ ] 完整业务集成测试

## 说明

本项目为个人学习与实践项目，用于验证工业协议接入与物联网数据链路的核心设计。
