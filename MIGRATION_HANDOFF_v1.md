# 迁移交接文档 v1

> 生成/保存时间：2026-12-16  
> 状态更新（2026-12-16 15:32）：交接文档 `MIGRATION_HANDOFF_v1.md` 已按用户要求提交为 `d282b79691087160d1c1d926f52e03b7c1219570`（短 SHA `d282b79`，提交说明“新增迁移交接文档”）并推送到 `origin/main`；随后执行两个模块全量 `mvn -B test`，46 个测试全部通过（见 6.2）。  
> 状态更新（2026-12-16 15:31）：入库质量检查代码已由用户审阅，提交为 `02fc348043d536e1b01fe37b8789fd16e3eadbb6`（短 SHA `02fc348`，提交说明“新增入库质量检查”）并推送到 `origin/main`。  
> 本次文档状态更新（将本文件改为最新状态）作为独立提交位于 `d282b79` 之后，只修改 `MIGRATION_HANDOFF_v1.md` 一个文件，完整 SHA 以 `git log -1` 为准。  
> 标注约定：【代码事实】来自仓库/运行环境；【对话意图】来自此前对话或经预览确认的方案；【不确定】无法由现有证据确认；【缺失】当前没有保留原文或文件。

## 0. 项目/任务一句话

【代码事实】这是一个 Java 17 + Spring Boot 3.3.5 的工业物联网实践项目 `IOT_lhy`：`modbus-driver` 通过 Modbus TCP 采集设备数据并发布到 EMQX MQTT，`iot-platform` 订阅报文、执行入库质量校验并批量写入 MySQL，同时提供设备/点位/任务管理、历史查询和控制指令接口。当前阶段“入库质量检查：未知设备和点位”的代码已完成、通过单元测试与临时端到端验证，并已提交推送（`02fc348`）；交接文档已提交推送（`d282b79`）；两模块全量 `mvn test` 已重跑并通过（46/46，见 6.2）；下一步等待用户选择下一阶段功能。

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
  - 入库质量检查（已提交于 `02fc348`）。

### 1.2 当前阶段范围（已通过预览确认并已实现）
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

### 1.3 之前讨论过的后续方向（尚未实施）
【对话意图】用户曾在讨论中提出：
- 控制命令生命周期：命令 ID、执行 ACK、超时状态查询；
- 默认 30 秒配置刷新造成的控制空窗，倾向于后续封装 WebSocket 时处理；
- 接口安全 JWT、过滤器、RBAC 权限控制作为独立模块后面一起做；
- 审计记录放到 Spring Security + JWT + 过滤器阶段再加；
- 多驱动实例横向扩展放到更后面；
- 用户要求阶段顺序为“先范围校验，再覆盖校验，再做入库质量检查”，前两项已完成。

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
7. 当前阶段经预览确认的附加边界：
   - 不改表结构、不加外键、不改驱动；
   - 被拒绝报文不进入死信；
   - 只做设备/点位质量校验，不扩展到数值质量校验。
8. 环境/数据安全（此前对话约束，来自摘要）：
   - 未经确认不得删除 MySQL 数据卷或执行 `docker compose down -v`；
   - 不要影响本地原有 `application.yaml` 的启动；
   - 测试后需清理临时数据与临时进程。

## 3. 技术栈、依赖与运行环境

### 3.1 当前机器环境（本次只读核对时确认）
- OS：Windows 11，Git Bash shell 环境。
- Java：OpenJDK `21.0.11`（Temurin 21.0.11+10-LTS）；两个 `pom.xml` 的编译目标均为 Java `17`。
- Maven：Apache Maven `3.9.16`，Maven home `G:\projects\develop\apache-maven-3.9.16`，默认 locale `zh_CN`，platform encoding UTF-8。
- Docker：Docker Desktop 已运行；核对时 `docker ps` 显示项目容器：
  - `my-mysql`：`mysql:8.0`，映射 `3307:3306`；
  - `my-emqx`：`emqx/emqx:latest`，映射 `1883:1883`、`18083:18083`；
  - `my-modbus-sim`：`oitc/modbus-server:latest`，映射 `1502:5020`。
  - 另有无关的 `docker-nginx-1`、`docker-api-1` 等容器在运行，不应操作。
- Python 3.13 曾用于临时脚本，但缺少 `paho.mqtt.client` 模块。
- 提交/推送/写交接文档操作未改变 Docker 容器状态。

### 3.2 Maven 依赖
【代码事实】`iot-platform/pom.xml`：
- parent：`org.springframework.boot:spring-boot-starter-parent:3.3.5`
- Java：`<java.version>17</java.version>`
- 依赖：
  - `spring-boot-starter-jdbc`
  - `spring-boot-starter-web`
  - `spring-boot-starter-validation`
  - `com.mysql:mysql-connector-j`（runtime，版本由 Spring Boot 管理）
  - `spring-boot-starter-test`（test）
  - `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5`
  - `com.baomidou:mybatis-plus-spring-boot3-starter:3.5.9`
  - `org.projectlombok:lombok`（optional）

`modbus-driver/pom.xml`：
- parent：Spring Boot `3.3.5`，Java `17`
- 依赖：
  - `spring-boot-starter`
  - `spring-web`
  - `spring-boot-starter-json`
  - `spring-boot-starter-test`（test）
  - `org.projectlombok:lombok`（optional）
  - `com.intelligt.modbus:jlibmodbus:1.2.9.7`
  - `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5`

### 3.3 基础设施配置
【代码事实】`docker-compose.yaml`：
- `emqx`：镜像 `emqx/emqx:latest`，容器名 `my-emqx`，端口 `1883:1883`、`18083:18083`。
- `mysql`：镜像 `mysql:8.0`，容器名 `my-mysql`，端口 `3307:3306`；环境变量 `MYSQL_ROOT_PASSWORD: ${MYSQL_ROOT_PASSWORD}`、`TZ: Asia/Shanghai`；命名卷 `mysql-data:/var/lib/mysql`；顶层声明 `volumes: mysql-data:`。
- `modbus-sim`：镜像 `oitc/modbus-server:latest`，容器名 `my-modbus-sim`，端口 `1502:5020`，`restart: always`。
- `.env.example` 内容：`MYSQL_ROOT_PASSWORD=123456`；本地 `.env` 存在（26 字节，Git 忽略）。
- 数据库：MySQL `iot_platform`，建表脚本 `sql/schema.sql` 与 `sql/02_device_task.sql`，表包括 `device`、`device_point`、`collection_task`、`device_data`。

## 4. 仓库信息：URL/分支/commit/未提交改动

### 4.1 Git 基础信息（核对与提交后）
- 仓库 URL：`https://github.com/changmenhaihu/IOT_lhy`
- `origin`：
  - fetch：`https://github.com/changmenhaihu/IOT_lhy`
  - push：`https://github.com/changmenhaihu/IOT_lhy`
- 当前分支：`main`，跟踪 `origin/main`。
- 当前 HEAD（交接文档提交，完整 SHA）：
  - `d282b79691087160d1c1d926f52e03b7c1219570`（短 SHA `d282b79`），提交说明：`新增迁移交接文档`。
  - 本地 `HEAD` 之上另有本次“文档状态更新”提交（只改 `MIGRATION_HANDOFF_v1.md`），其完整 SHA 以 `git log -1` 为准。
- 上一提交（代码提交，完整 SHA）：
  - `02fc348043d536e1b01fe37b8789fd16e3eadbb6`（短 SHA `02fc348`），提交说明：`新增入库质量检查`。
- 推送结果（交接文档）：`To https://github.com/changmenhaihu/IOT_lhy`，`02fc348..d282b79 main -> main`；推送后 `git rev-list --left-right --count origin/main...HEAD` 输出 `0 0`，本地 `main` 与 `origin/main` 同步。
- 推送结果（更早的代码提交）：`ebc09ea..02fc348 main -> main`。
- 工作区状态：
  - 已跟踪文件无未提交修改，无未跟踪文件；`MIGRATION_HANDOFF_v1.md` 已纳入 Git 跟踪（提交 `d282b79`）。
- 最近提交记录：
  - （文档状态更新提交：仅修改 `MIGRATION_HANDOFF_v1.md`，SHA 以 `git log -1` 为准）
  - `d282b79691087160d1c1d926f52e03b7c1219570` `新增迁移交接文档`
  - `02fc348043d536e1b01fe37b8789fd16e3eadbb6` `新增入库质量检查`
  - `ebc09ea6adadcb9259ca2cbc67bc9da5c8cd51fc` `新增控制值范围与任务覆盖校验`
  - `76a21f8de713f791374ed399bef5f792a3e239eb` `支持按设备点位路由控制指令`
  - `cff55aaf875f681ec05aac77d41efab3085510de` `新增设备点位任务管理与点位过滤查询`
  - `a8c4b6047ee464cc9aa1a7c0c54b8484d71897cb` `使用命名卷持久化 MySQL 数据`
  - `12aa5f41c771b150a1f5fb369c948e6df4cecf0f` `支持点位标识入库与多设备数据订阅`
  - `0e2217795357d842160e55648ad7ea17eb52ab52` `整理驱动与平台代码`
  - `f32dd19a4ea96bdf60954d6870bf4c5af31a2f82` `重构驱动侧配置加载与多任务采集调度`
  - `47ee402f91e4d299b797ffa82cdf92efafce9500` `添加采集配置快照接口`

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

## 5. 关键文件、目录、入口、配置

### 5.1 项目结构
```text
C:\Users\29307\Desktop\iot-project\
├── .env                    # 本地环境变量，Git 忽略，内容未读取
├── .env.example            # MYSQL_ROOT_PASSWORD=123456
├── .gitignore
├── README.md
├── MIGRATION_HANDOFF_v1.md # 本交接文档（已提交并推送：d282b79）
├── docker-compose.yaml
├── sql/
│   ├── schema.sql          # 建库 + device_data 旧表结构
│   └── 02_device_task.sql  # device / device_point / collection_task + 旧表迁移 + 种子数据
├── iot-platform/
│   ├── pom.xml
│   ├── src/main/java/org/lhy/iotplatform/...
│   ├── src/main/resources/application.example.yaml
│   ├── src/main/resources/application.yaml   # 本地配置，Git 忽略
│   └── src/test/java/org/lhy/iotplatform/...
└── modbus-driver/
    ├── pom.xml
    ├── src/main/java/org/lhy/modbusdriver/...
    └── src/main/resources/application.example.yaml / application.yaml（后者 Git 忽略）
```

### 5.2 平台侧关键类
- `org.lhy.iotplatform.IotPlatformApplication`
  - 注解：`@SpringBootApplication`、`@EnableScheduling`、`@ConfigurationPropertiesScan`。
- `org.lhy.iotplatform.DataSubscriber`
  - 实现 `CommandLineRunner`，MQTT 订阅端：`cleanSession=false`、`automaticReconnect=true`。
  - 启动时先取消旧固定订阅 `device/sim-01/data`，再订阅配置主题（默认 `device/+/data`，QoS 1）。
  - 回调中调用 `deviceDataService.onMessage(extractDeviceId(t), payload)`。
  - `static String extractDeviceId(String topic)`：要求前缀 `device/`、后缀 `/data`，且中间设备号非空、不含 `/`，否则返回 `null`。
  - `@PreDestroy shutdown()` 断开并关闭 MQTT client。
- 入库质量包 `org.lhy.iotplatform.ingest`：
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
  - `MqttProperties`（`@ConfigurationProperties(prefix = "iot.mqtt")`）：`brokerUrl="tcp://localhost:1883"`、`subscriberClientId="iot-platform-sub"`、`publisherClientIdPrefix="platform-publisher-"`、`dataTopic="device/+/data"`、`qos=1`。
- 控制校验相关：
  - `org.lhy.iotplatform.validation.PointValueValidator`：
    - 支持 `UINT16/INT16` 需 1 个寄存器，`UINT32/INT32/FLOAT32` 需 2 个寄存器；
    - 32 位类型校验字节序 `ABCD/CDAB/BADC/DCBA`；
    - `scaleFactor` 不能为 0；整型按 `(value - offset) / scale` 换算后必须为整数并校验 `UINT16/INT16/UINT32/INT32` 范围；`FLOAT32` 校验有限值范围。
  - `org.lhy.iotplatform.validation.TaskCoverageValidator`：
    - `MAX_REGISTERS_PER_READ = 125`，地址范围上限 `65536`；
    - 任务必须启用、`id > 0`、地址/数量/轮询周期合法（`pollIntervalMs >= 1`），点位起止需完整落在任一有效任务范围内。
  - `ControlController`：`@RequestMapping("/api/devices/{deviceId}/points/{pointKey}")` + `@PostMapping("/control")`；发布前依次校验设备启用、点位启用、`writable=true`、`TaskCoverageValidator.isCovered(...)`、`PointValueValidator.validate(...)`，然后发布 `device/{deviceId}/cmd`，payload 为 `{"pointKey": ..., "value": ...}`；当前无执行 ACK。
- 死信与异常处理：
  - `DeadLetterWriter.write(data, attempts, errorType, error)`：写入 `iot.ingest.dead-letter-dir` 下 `yyyy-MM-dd.jsonl`；entry 字段 `failedAt`、`errorType`、`error`、`attempts`、`payload{deviceId, pointKey, metricValue, receivedAt}`；方法 `synchronized`。
  - `GlobalExceptionHandler`：`ApiException`、参数校验、约束冲突、请求体不可读（返回 `400` “请求体格式错误”）、类型不匹配、数据约束冲突（`409`）、未知异常（`500`）统一转 `ApiError`。

### 5.3 平台 REST API 清单（代码中存在）
- 设备：`GET/POST /api/devices`、`GET/PUT/DELETE /api/devices/{deviceId}`（DELETE 支持 `cascade`，默认 `false`）。
- 点位：`GET/POST /api/devices/{deviceId}/points`、`PUT/DELETE /api/devices/{deviceId}/points/{pointKey}`。
- 采集任务：`GET/POST /api/devices/{deviceId}/tasks`、`PUT/DELETE /api/devices/{deviceId}/tasks/{taskId}`。
- 配置快照：`GET /api/collector/config`。
- 历史数据：`GET /api/devices/{deviceId}/data`，可选参数 `pointKey`、`from`、`to`、`limit`（默认 100，上限 500）。
- 控制：`POST /api/devices/{deviceId}/points/{pointKey}/control`，请求体 `{"value": ...}`。
- 说明：管理接口成功响应直接返回实体 JSON，未包统一 `code/message/data`；错误由 `GlobalExceptionHandler` 返回 `ApiError`。

### 5.4 驱动侧关键文件
- 入口：`modbus-driver/src/main/java/org/lhy/modbusdriver/ModbusDriverApplication.java`（`@SpringBootApplication`、`@ConfigurationPropertiesScan`、`@EnableScheduling`）。
- `CollectorRuntime`：启动时连接 MQTT、加载配置；`@PreDestroy shutdown()` 顺序：`configLoader.stop()` → `taskScheduler.shutdown()` → `mqttGateway.close()` → `connectionManager.closeAll()`。
- `CollectorTaskScheduler`：
  - `ScheduledThreadPoolExecutor`，线程池大小默认 4；
  - `schedule(runtime, task)` 以 `pollIntervalMs` 固定延迟调度，按 `taskId` 保存 `ScheduledFuture`；
  - `shutdown()` 调用 `executor.shutdown()` 和 `awaitTermination(shutdownJoinTimeoutMs=6000 ms)`，超时则 `shutdownNow()` 并记录 WARN。
- `DeviceConnectionManager`：
  - 每设备 `DeviceSession` 带 `ReentrantLock`；
  - 正常采集/控制访问 `tryLock(properties.getDeviceLockWaitMs())`（默认 1000ms），拿不到锁跳过；
  - `closeAndRemove` 使用 `tryLock(CLOSE_LOCK_TIMEOUT_SECONDS=3, TimeUnit.SECONDS)`，超时记录“获取锁超时，放弃断开 Modbus 模拟器连接……”并返回；
  - 连接断开时重连带指数退避 1s→30s，±20% 抖动。
- `CommandHandler`：
  - 通过 `TaskRegistry.findPoint(deviceId, pointKey)` 定位点位绑定；
  - 校验 `point.writable()`、`PointEncoder.encode(value, point)`；
  - 写入地址使用 `int address = point.registerAddress();`（当前代码不再写任务起始地址）；
  - 单寄存器 `writeSingleRegister`，多寄存器 `writeMultipleRegisters`。
- 其他关键类：`CollectorConfigLoader`、`CollectorTaskExecutor`、`TaskRegistry`、`TaskRuntime`、`PointDecoder`、`PointEncoder`、`MqttGateway`、`DeviceConnectionManager`；配置类 `CollectorProperties`、`MqttProperties`。
- 驱动默认配置（`CollectorProperties` / `application.example.yaml`）：
  - `iot.collector.config-url=http://localhost:8080/api/collector/config`
  - `refresh-interval-ms=30000`
  - `request-timeout-ms=3000`
  - `device-lock-wait-ms=1000`
  - `scheduler-pool-size=4`
  - `shutdown-join-timeout-ms=6000`
  - `reconnect-base-backoff-ms=1000`
  - `reconnect-max-backoff-ms=30000`
  - MQTT：`broker-url=tcp://localhost:1883`、`client-id=modbus-driver-01`、`qos=1`。

### 5.5 配置示例文件
- `iot-platform/src/main/resources/application.example.yaml`：
  - `spring.datasource.url=jdbc:mysql://127.0.0.1:3307/iot_platform?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true`
  - `username: root`，`password: ${MYSQL_ROOT_PASSWORD:123456}`，`driver-class-name: com.mysql.cj.jdbc.Driver`
  - `mybatis-plus.configuration.map-underscore-to-camel-case: true`
  - `iot.mqtt.broker-url: tcp://localhost:1883`、`subscriber-client-id: iot-platform-sub`、`publisher-client-id-prefix: platform-publisher-`、`data-topic: device/+/data`、`qos: 1`
  - `iot.ingest`：`batch-size: 100`、`flush-interval-ms: 500`、`retry-base-backoff-ms: 1000`、`retry-max-backoff-ms: 30000`、`record-max-attempts: 3`、`queue-capacity: 10000`、`dead-letter-dir: data/dead-letter`
  - `iot.ingest.quality`：`refresh-interval-ms: 30000`、`negative-cache-ttl-ms: 5000`、`summary-interval-ms: 60000`
- 两个项目的 `application.example.yaml` 都不会被 Spring Boot 自动加载；只有复制/重命名为本地 `application.yaml` 才生效。本地 `application.yaml` 已存在，禁止覆盖，禁止提交。

## 6. 构建/运行/测试命令及当前结果

### 6.1 常规启动命令（README）
```bash
# 基础设施
docker compose up -d

# 初始化数据库（示例）
docker exec -i my-mysql mysql -uroot -p123456 < sql/schema.sql

# 本地配置（已有时不要覆盖）
cp iot-platform/src/main/resources/application.example.yaml iot-platform/src/main/resources/application.yaml
cp modbus-driver/src/main/resources/application.example.yaml modbus-driver/src/main/resources/application.yaml

# 平台
cd iot-platform && mvn spring-boot:run

# 驱动
cd modbus-driver && mvn spring-boot:run
```

### 6.2 单元测试与全量测试结果

#### 6.2.1 全量测试（2026-12-16 15:32 重跑，最新结果）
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

本次全量运行的关键事实：
- `IotPlatformApplicationTests.contextLoads` 本次实际重跑通过（日志时间 15:32:14~15:32:17，日志原文 `Started IotPlatformApplicationTests in 3.417 seconds`）：连接本地 MySQL（`HikariPool-1 - Start completed`）与 EMQX（`MQTT 发布客户端已连接`、`DataSubscriber` 订阅 `device/+/data`）；运行期间无数据拒收/注册表异常日志，未生成 `iot-platform/data` 或死信文件。
- `ModbusDriverApplicationTests.contextLoads` 本次实际重跑通过（日志时间 15:32:25~15:32:27，日志原文 `Started ModbusDriverApplicationTests in 1.556 seconds`）：连接 MQTT 并订阅 `device/+/cmd`；按本地配置请求默认 `config-url=http://localhost:8080/api/collector/config` 时，被 8080 端口上无关项目 `TomShopApplication` 返回 `401 Unauthorized`，`CollectorConfigLoader` 记录 WARN `拉取采集配置失败，保留上一版配置: org.springframework.web.client.HttpClientErrorException$Unauthorized: 401 : ...`，测试仍通过，未调度任何采集任务、未写库。
- 测试进程（PID 44360、41928）随 Maven 结束已退出；8081 端口未监听。
- `modbus-driver` 构建时 Maven 输出非致命模型警告：`[WARNING] The POM for com.intelligt.modbus:jlibmodbus:jar:1.2.9.7 is invalid ...` 及 `[ERROR] 'dependencies.dependency.systemPath' for javax.comm:comm:jar must specify an absolute path but is ${project.basedir}/lib/comm.jar`；这是 jlibmodbus 传递依赖 `javax.comm` 的已知模型问题，不影响 `BUILD SUCCESS`。

#### 6.2.2 历史记录：当前阶段 targeted 单元测试（提交前执行）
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

说明：上述 33 个测试已包含在 6.2.1 的全量结果中；`IotPlatformApplicationTests` 的旧报告（2026-12-14 15:24:09）已被本次全量运行覆盖，Surefire 报告中该类的 Tests run 为 1、Failures 0。

### 6.3 打包结果
此前执行：
```bash
cd "/c/Users/29307/Desktop/iot-project/iot-platform"
mvn -q -DskipTests package
```
结果：`PACKAGE_OK`。产物：
- `iot-platform/target/iot-platform-0.0.1-SNAPSHOT.jar`（约 29 MB，Dec 16 14:51）；
- `modbus-driver/target/modbus-driver-0.0.1-SNAPSHOT.jar`（约 17 MB，Dec 15 15:42）。

### 6.4 当前阶段临时 E2E 运行命令（已执行后停止）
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
# 按路径暂存 17 个文件（6 修改 + 11 新增）后
git commit -m "新增入库质量检查"
git push origin main
# 结果：ebc09ea..02fc348  main -> main

# 交接文档提交
git add MIGRATION_HANDOFF_v1.md
git commit -m "新增迁移交接文档"
git push origin main
# 结果：02fc348..d282b79  main -> main

# 本次：将交接文档更新为最新状态（仅修改 MIGRATION_HANDOFF_v1.md）
git add MIGRATION_HANDOFF_v1.md
git commit -m "更新迁移交接文档至最新状态"
git push origin main
# 结果：d282b79..<本次提交>  main -> main
```

## 7. 当前状态：能运行什么、不能运行什么、已知报错

### 7.1 当前运行状态
- 代码仓库：`d282b79`（`新增迁移交接文档`）之上为本次文档状态更新提交；`origin/main` 同步；已跟踪文件无未提交修改，无未跟踪文件，工作区干净。
- Docker 项目容器（2026-12-16 15:31 左右 `docker ps` 核对）：`my-mysql`、`my-emqx`、`my-modbus-sim` 正在运行（另有无关 `docker-*` 容器，不要操作）。提交/推送/测试/更新文档期间未改动容器状态。
- 临时平台（8081）和临时驱动（Windows PID 27596 / 31412）已停止；8081 端口当前未监听（全量测试后再次确认）。
- 本地 8080 端口：已核对，由无关项目 `com.tom.tomshop.TomShopApplication`（`G:\projects\develop\jdk\bin\java.exe`，Windows PID 41536）监听，不是 `iot-platform`；`iot-platform` 默认 8080 与驱动当前均未在本机运行。全量测试期间驱动上下文测试向 8080 拉取采集配置收到该项目的 `401`（详见 6.2.1），未影响测试结果。
- 全量测试后工作区未产生 `iot-platform/data` 或死信文件；测试日志在 `/tmp/iot-platform-full-test.log`、`/tmp/modbus-driver-full-test.log`（临时文件，不属于仓库）。
- 当前没有正在运行的已知报错；临时验证发现的异常/失败见第 9 节。

### 7.2 当前数据库状态（停写前只读查询，清理后）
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

### 7.3 E2E 验证结果（提交前已完成）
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
- 当前代码无已知编译/运行错误。
- 历史失败/报错详见第 9 节；其中 `curl` 发送中文 JSON 返回 400、`quantity` 列不存在、`ls data/dead-letter` 目录不存在均为已解决/预期情况，不是当前代码缺陷。

## 8. 已确认事实与关键决策

### 8.1 已确认代码事实
- 【代码事实】`DataSubscriber` 从主题提取 `topicDeviceId` 后调用 `DeviceDataService.onMessage(String topicDeviceId, String json)`。
- 【代码事实】`DeviceDataServiceImpl.onMessage` 在入队前调用 `IngestMessageValidator`；拒绝只调 `IngestQualityMonitor.recordRejected` 并返回，不入队、不写 DB、不写死信；通过才计数并入队。
- 【代码事实】校验覆盖：JSON 合法性、非空 `deviceId`、主题/报文 `deviceId` 一致、设备存在且启用、点位存在且启用；缺失/空白 `pointKey` 为 `value`。
- 【代码事实】`IngestDeviceRegistry` 使用不可变 `volatile Snapshot`，读路径 `check()` 不查 DB；启动刷新、30 秒调度刷新、管理接口提交后事件刷新；快照未命中才回源 DB；TTL 5s 负缓存，最多 10,000 条，刷新或溢出清空；回源异常 fail-closed 返回 `REGISTRY_UNAVAILABLE` 且不缓存。
- 【代码事实】设备/点位增删改的实际方法发布 `DeviceConfigChangedEvent`，任务增删改不发布；`@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)` 触发刷新。
- 【代码事实】`IngestQualityMonitor` 按原因计数；WARN 60 秒节流，输出 `suppressed`；汇总 60 秒间隔按增量输出，空闲不输出。
- 【代码事实】平台侧控制校验链路：设备启用 → 点位启用 → `writable=true` → `TaskCoverageValidator` → `PointValueValidator` → MQTT 发布；当前无执行 ACK。
- 【代码事实】当前阶段没有修改 `sql/` 与 `modbus-driver/`；本次提交只包含平台侧、测试、README、示例配置，共 17 个文件。
- 【代码事实】当前仓库状态（交接文档提交 + 全量测试后）：
  - `main` 与 `origin/main` 同步在 `d282b79691087160d1c1d926f52e03b7c1219570`（`新增迁移交接文档`，其前一个提交为 `02fc348` 入库质量检查）；本文件随后以“更新迁移交接文档至最新状态”提交推送，`HEAD` 完整 SHA 以 `git log -1` 为准；
  - 交接文档 `MIGRATION_HANDOFF_v1.md` 已纳入 Git 跟踪，工作区干净、无未跟踪文件；
  - 两个模块全量 `mvn -B test` 已重跑并通过：46/46（iot-platform 34 个，modbus-driver 12 个），0 失败/错误/跳过；详见 6.2.1；
  - 临时 8081 端口未监听；8080 由无关的 `TomShopApplication` 占用，`iot-platform`/驱动未在本机运行；
  - 数据库保留原始 `sim-01/value` 配置、任务 1，临时 `verify-temp` 已删除，未留死信目录（全量测试未新增数据或死信）；
  - 项目三个 Docker 容器（`my-mysql`、`my-emqx`、`my-modbus-sim`）保持运行。

### 8.2 已做决策及理由（对话意图/预览确认）
- **校验前置到入队前**：避免非法/未知数据占用 `ConcurrentLinkedQueue` 容量、污染 `device_data`，并保证质量拒绝不进死信；死信仅用于“数据已通过质量检查但持久化失败、可重放”的场景。
- **内存不可变快照 + 事件刷新**：MQTT 回调热路径不逐条查 DB；管理接口变更通过事务提交后事件立即刷新，减少 30 秒定时刷新窗口对入库校验的影响；`refresh()` 失败保留旧快照，避免 DB 抖动导致全量误拒。
- **回源 + 短负缓存**：快照未命中时回源一次以容忍尚未进入快照的合法实体；未知/禁用实体进入 5 秒短负缓存，防止异常设备号持续打 DB；缓存上限 10,000，超限直接清空以控制内存。
- **fail-closed**：回源查询异常返回 `REGISTRY_UNAVAILABLE` 且不写负缓存，宁可暂拒也不放行未确认实体；该原因在日志和汇总中可见。
- **`pointKey` 缺失/空白回退 `value`**：保持既有旧报文/旧驱动兼容性。
- **只在接收时校验**：不回溯删除已入队数据；删除设备/点位不删除历史数据，使用历史数据保留语义而非 FK 级联清理。
- **节流日志 + 汇总**：按 `(reason, deviceId, pointKey)` 60 秒节流，避免异常设备打爆日志；60 秒汇总按原因输出增量，便于观察质量但不刷屏。
- **之前阶段已经确定的策略**：连接故障整批回队指数退避不消耗单条重试次数；数据故障逐条隔离，单条最多 3 次后写本地 JSONL 死信；有界队列淘汰最旧记录；批量插入由 `TransactionTemplate` 包裹。
- **控制校验顺序**：先做静态存在/启用/可写/覆盖校验，再做数值范围换算校验，最后才发布 MQTT；平台与驱动双重校验；当前接口返回成功仅表示已发布，不表示设备执行成功。
- **优雅关闭**：驱动先停配置加载/调度线程池/MQTT，再关闭 Modbus 连接；关闭连接获取锁采用限时 `tryLock`，超时记录日志并放弃，防止被网络阻塞的采集线程拖死关闭流程。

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
11. **全量测试启动真实上下文时的外部依赖与 8080 端口 401**
    - 事实（2026-12-16 15:32 全量 `mvn -B test` 日志）：`IotPlatformApplicationTests` 会连接本地 MySQL 与 EMQX（订阅 `device/+/data`）；`ModbusDriverApplicationTests` 会连接 MQTT（订阅 `device/+/cmd`）并按默认 `config-url=http://localhost:8080/api/collector/config` 拉取配置。
    - 现象：8080 上运行的是无关项目 `TomShopApplication`，对配置请求返回 `401 Unauthorized`（`{"code":401,"message":"请先登录后再操作",...}`），驱动记录 `WARN 拉取采集配置失败，保留上一版配置: ...HttpClientErrorException$Unauthorized: 401...`；测试仍通过，未调度任务、未写库、未产生死信。
    - 不要误判：该 401 不是 `iot-platform` 返回，也不是本项目代码缺陷；全量测试前需确认本地 MySQL/EMQX 可用，且知道 8080 可能是其他项目。
    - 另：`modbus-driver` 的 Maven 构建会输出 `[ERROR] 'dependencies.dependency.systemPath' for javax.comm:comm:jar must specify an absolute path but is ${project.basedir}/lib/comm.jar` 模型警告，属 jlibmodbus 传递依赖问题，不影响 `BUILD SUCCESS`，不要当作测试失败。

### 9.2 禁区/不要重复的动作
- 未经预览和用户明确确认，不修改文件、不提交、不推送；用户已明确批准并完成 `02fc348`（入库质量代码）、`d282b79`（交接文档）及本次交接文档状态更新的提交推送，后续新改动（含对交接文档内容的修改）仍遵循先预览再确认。
- 不提交/不暂存：`.env`、`iot-platform/.../application.yaml`、`modbus-driver/.../application.yaml`、`data/dead-letter/`、`iot-code.jpg`；不覆盖已有本地 `application.yaml`；不把 `.example.yaml` 改成自动加载名。
- 不删除 MySQL 数据卷、不执行 `docker compose down -v`、不清空 `device_data` 历史数据；数据库测试数据清理前需确认范围并记录。
- 不操作无关 Docker 容器（`docker-*` 等不是本项目容器）。
- 不把 `REGISTRY_UNAVAILABLE` 说成已经过 E2E 实测；目前只有单元测试证据。
- 不在当前阶段擅自加表/加 FK、改驱动代码、校验任务覆盖/`writable`/NaN/Infinity。
- 不用 Python paho 直接假设环境可用；不把中文 JSON 直接塞 Git Bash `curl -d`。
- 不用 MSYS `kill` 停 Windows Java；不发无 PID 确认的 `taskkill`。
- 不让被拒绝数据进入死信；不把质量拒绝和持久化失败混为一谈。
- 不要把历史 `humidity`、`sim-02/temperature` 行误认为本次 E2E 残留或随意删除。
- 不要重新运行临时 E2E 后忘记停止 8081 平台/驱动或遗留测试点位。
- `MIGRATION_HANDOFF_v1.md` 已按用户明确要求提交入库（`d282b79`）；不要擅自把 `.env`、本地 `application.yaml`、死信目录、`iot-code.jpg` 等敏感/本地文件混入文档相关提交。

## 10. 待办事项（按优先级）

### P0：已完成 / 新会话先确认
1. **已完成：审阅并提交推送入库质量改动**
   - 用户已审阅，提交 `02fc348043d536e1b01fe37b8789fd16e3eadbb6`，已推送 `ebc09ea..02fc348 main -> main`；
   - 提交包含 17 个文件（6 修改 + 11 新增），未包含 `.env`、本地 `application.yaml`、死信目录或 `iot-code.jpg`。
2. **已完成：保存、提交并推送交接文档**
   - 本文件已保存到 `C:\Users\29307\Desktop\iot-project\MIGRATION_HANDOFF_v1.md`，并提交为 `d282b79691087160d1c1d926f52e03b7c1219570`（`新增迁移交接文档`），已推送 `02fc348..d282b79 main -> main`；
   - 本次“更新迁移交接文档至最新状态”提交仅修改本文件，其 SHA 以 `git log -1` 为准。
3. **已完成：全量测试**
   - 2026-12-16 15:32 在两个模块分别执行全量 `mvn -B test`，均 `BUILD SUCCESS`；合计 46 个测试通过（iot-platform 34 个，含本次重跑的 `IotPlatformApplicationTests` 1 个；modbus-driver 12 个，含本次重跑的 `ModbusDriverApplicationTests` 1 个），0 失败/错误/跳过，详见 6.2.1；
   - 测试依赖本地 MySQL/EMQX 运行（当时均可用）；未产生死信或数据库新增数据。

### P1：下一阶段功能（等待用户选择，不得自行开工）
- 选项 A：指令生命周期管理：控制指令 ID、设备 ACK、超时重试、执行状态查询；
- 选项 B：WebSocket 实时看板/推送，并处理驱动 30 秒配置刷新带来的控制空窗；
- 选项 C：接口安全模块：Spring Security + JWT + 过滤器 + RBAC，并在该阶段补审计记录；
- 选项 D：死信重放与管理接口；
- 选项 E：设备在线/离线检测（心跳/MQTT 遗嘱）与告警；
- 选项 F：OpenAPI 文档、Testcontainers 集成测试、GitHub Actions CI；
- 多驱动实例横向扩展按用户之前意向放到更后面。

### P2：质量与工程化
- 增加真实数据库集成测试/Testcontainers 覆盖 `REGISTRY_UNAVAILABLE`、负缓存过期刷新、死信写入与恢复；
- 视需求补充 E2E 脚本化验证，避免手工 `/tmp` helper 与清理遗漏；
- 保持 README 与控制/质量行为同步；
- 检查并处理无关历史数据是否保留（先问用户，不能擅自删）；
- 交接文档已纳入 Git 管理；后续每轮状态更新先预览确认，再提交推送。

## 11. 开放问题/需要用户确认

1. **下一阶段做哪一项？** 此前用户提出过指令生命周期、WebSocket、JWT/RBAC/审计、多驱动扩展等，但当前没有明确选定下一项。
2. **交接文档是否纳入仓库？** 已解决：用户明确要求提交并推送，文档已以 `d282b79` 入库，本次状态更新也随文档提交；后续是否继续在仓库中维护该文档由用户决定。
3. **审计归属**：用户曾问“审计放在 Springsecurity+JWT+过滤器阶段再加可以吗”，目前看是按用户意向挂到安全阶段，但仍建议作为新会话确认项【对话意向，未最终书面冻结】。
4. **30 秒配置刷新控制空窗**：用户提出“等封装 websoket 的时候来做”，是否作为下一阶段 WebSocket 范围的一部分，尚未最终确认。
5. **全量 `mvn test` 与集成测试要求**：全量单元测试已于 2026-12-16 15:32 跑通（46/46，见 6.2.1）；是否需要进一步引入 Testcontainers/真实 DB 集成测试、是否将全量测试作为提交前硬性要求，尚未确认。
6. **历史数据保留策略**：当前 DB 还保留旧的 `sim-01/humidity`、`sim-02/temperature` 及 `sim-01/value` 历史行（含临时驱动运行产生的正常模拟数据）；是否应清理成演示基线数据，需要用户决定。
7. **本地运行状态**：已核对 8080 被无关项目 `TomShopApplication` 占用，`iot-platform` 与驱动当前均未在本机运行，8081 空闲；新会话是否需要重新启动完整链路验证，需要确认。
8. **无关 Docker 容器**：机器上同时有 `docker-*` 一组容器，是否与用户其他项目有关未知；不要触碰。

## 12. 不确定或可能因压缩丢失的信息

### 12.1 摘要与实际代码逐项核对（迁移前只读核对；提交后状态已更新）
| 摘要条目 | 实际代码/仓库核对结果 | 结论 |
|---|---|---|
| 新增 `config/IngestQualityProperties.java`，前缀 `iot.ingest.quality`、默认 30000/5000/60000 | 文件存在；`@Data` + `@ConfigurationProperties(prefix = "iot.ingest.quality")`；字段与默认值一致 | 一致 |
| 新增 `event/DeviceConfigChangedEvent.java` 空事件 | 文件存在，`public final class DeviceConfigChangedEvent {}` | 一致 |
| `IngestRejectionReason` 8 个枚举值 | 文件存在，枚举名与顺序一致 | 一致 |
| `IngestValidationResult` record + accepted/rejected 工厂 | 文件存在，字段、`accepted()`、工厂方法一致 | 一致 |
| `IngestDeviceRegistry`：启动/30s/after-commit 刷新，不可变快照，5s 负缓存，10k 上限，回源 DB，fail-closed，刷新失败保留旧快照 | 源码确认全部逻辑存在；定时/事件注解、日志格式、异常返回 `REGISTRY_UNAVAILABLE` 一致；`negativeCache.clear()` 在刷新成功及溢出时执行 | 一致 |
| `IngestMessageValidator`：JSON、deviceId、topic mismatch、设备点位校验、pointKey 回落、trim、时间戳 Asia/Shanghai | 校验顺序与原因一致；**细节更正**：`pointKey` 的空白回退/trim 实际在 `DeviceDataConvert.toEntity` 中完成，`IngestMessageValidator` 中只 trim `deviceId`；`pointKey` 从转换后实体读取 | 基本一致，位置细节需更正 |
| `IngestQualityMonitor`：计数、60s WARN 节流、`suppressed`、60s 汇总、空闲跳过 | 源码一致；WARN/汇总文案和字段一致；测试 4 个 | 一致 |
| `DataSubscriber` 回调改为 `onMessage(extractDeviceId(t), payload)` 并新增 `extractDeviceId` | 源码 diff 一致；测试文件存在且含 1 个测试 | 一致 |
| `DeviceDataService/Impl` 签名变更、移除 `ObjectMapper` 解析、校验后入队、拒绝只记录统计 | 源码 diff 一致；原 `parse` 方法移除；批量/重试/死信部分无改动 | 一致 |
| `DeviceManagementServiceImpl` 设备/点位增删改成功后发布事件，任务不发布 | 源码 diff 确认 6 个方法调用 `publishConfigChanged()`；任务方法无调用 | 一致 |
| `application.example.yaml`、README 已更新 | diff 确认质量配置块、README 校验规则/设计/限制/路线图已改 | 一致 |
| 工作区改动文件列表 | 17 个文件全部进入提交 `02fc348`；随后 `MIGRATION_HANDOFF_v1.md`（1 个文件）进入提交 `d282b79`；当前工作区干净、无未跟踪文件 | 一致（已提交） |
| “32 个 targeted tests passed” | Surefire 最近报告：6 个 targeted 类共 **33** 个测试通过（DataSubscriber 1 + IngestDeviceRegistry 7 + IngestMessageValidator 6 + IngestQualityMonitor 4 + PointValueValidator 7 + TaskCoverageValidator 8）；`IotPlatformApplicationTests` 1 个已于 2026-12-16 15:32 全量测试中重跑通过，两模块全量合计 **46** 个通过 | **早期摘要不一致，应为 33（targeted）/ 46（全量）** |
| 全量 `mvn test` 状态 | 2026-12-16 15:32 两模块全量 `mvn -B test` 均 BUILD SUCCESS：iot-platform 34 个、modbus-driver 12 个，0 失败/错误/跳过 | 已重跑验证 |
| E2E 基线、拒绝原因、临时点位/设备、20 条 flood 节流、60s 后 `suppressed=19`、清理结果 | 不能在当前仓库静态重放，但停写前已实际执行；最终只读核对确认：临时端口 8081 关闭、无 verify-temp 点、无死信目录、项目容器仍运行、DB 最终计数符合清理后状态 | 对话证据，最终状态一致；原始日志已删除无法复核全文 |
| “不改 DB schema/FK、不改驱动” | 提交 `02fc348` 不涉及 `sql/`、不涉及 `modbus-driver/` | 一致 |
| 测试后清理：临时点/合成值删除、临时进程停止 | 当前 DB 无 `verify-temp`、无 `555/557/558/559` 合成值；`verify-temp` 删除前 19 行及 4 个合成值共 23 行已清理；Docker 容器未停；临时 8081 不可达 | 一致 |

核对结论：**入库质量阶段实现与摘要高度一致；唯一明确事实性差异是测试数量（早期摘要 32 → targeted 实际 33，全量 46）；`pointKey` trim 的实现位置比摘要描述更具体（在 `DeviceDataConvert`）；E2E 原始日志已删除，只能依据停写前对话记录和最终环境状态复核。代码已于 2026-12-16 提交推送为 `02fc348`，交接文档提交推送为 `d282b79`；随后两模块全量 `mvn -B test` 46/46 通过，本次交接文档状态更新提交仅修改本文件。**

### 12.2 不确定或丢失信息
- **上下文压缩次数**：我可见的是至少 1 次自动摘要注入；系统未暴露累计压缩次数及损失率/召回率，无法量化【不确定】。
- **早期对话原话**：除第 2 节引用的内容外，很多用户消息、助手分析与工具输出只剩摘要，无法逐字恢复【缺失】；入库质量“预览”的完整原文未逐字保留，只能确认用户以“按此实现”批准及摘要中的决策清单【不确定全文】。
- **E2E 原始日志/helper**：`/tmp/MqttPublish.java`、`/tmp/iot-quality-platform.log`、`/tmp/iot-quality-driver.log`、测试日志和 PID 文件已删除；E2E 细节来自停写前对话记录与摘要【缺失原始文件】。
- **历史 Docker/my-mysql 报错全文**：曾记录 Docker daemon 连接失败及容器退出，但原始错误字符串未完整保留【不确定】。
- **本地配置/凭据**：未读取本地 `.env` 与 `application.yaml` 内容，避免泄露；实际端口、密码和本地覆盖项可能与示例不同【不确定】；`docker-compose.yaml` 和示例配置中的值已核对。
- **MySQL 卷名**：README 写明命名卷 `iot-project_mysql-data`，本次未执行 `docker volume ls` 复核【不确定】。
- **驱动关闭历史实现细节**：用户曾要求 `collectThread.join(6000)`；当前代码实际为 `CollectorTaskScheduler` 使用 `ScheduledThreadPoolExecutor.awaitTermination(shutdownJoinTimeoutMs=6000)`，以及 `DeviceConnectionManager` 的 3 秒 `tryLock` 关闭逻辑；早期具体改动过程在摘要中未完整保留【不确定历史细节】。
- **全量测试状态**：已于 2026-12-16 15:32 实际执行两模块全量 `mvn -B test`，46/46 通过（见 6.2.1）；Surefire 报告中 `IotPlatformApplicationTests` 与 `ModbusDriverApplicationTests` 均为本次运行结果，不再是旧报告。全量测试日志保存在 `/tmp/iot-platform-full-test.log`、`/tmp/modbus-driver-full-test.log`，属于临时文件，后续可能被清理【当前存在】。
- **默认端口 8080 当前状态**：已核对 8080 由无关项目 `TomShopApplication`（Windows PID 41536）监听，非 `iot-platform`；`iot-platform` 默认 8080 与驱动当前均未在本机运行，8081 未监听。PID 可能随本项目外进程变化，新会话需重新核对【核对时间 2026-12-16 15:31~15:33】。
- **旧功能未在本轮重新验证**：控制接口、配置快照、驱动热更新等已在之前阶段验证/提交，本次只读检查源码与 README，未重新跑其完整 E2E【对话证据 + 代码事实，非本轮实测】。

## 13. 新会话开场建议（下一步先做什么）

1. **先读本交接文档 + 只读检查**：
   ```bash
   cd "/c/Users/29307/Desktop/iot-project"
   git status --short --branch
   git log -4 --oneline
   ```
   预期 `HEAD` 为交接文档相关提交（`d282b79` 或之后的文档更新提交）、`main...origin/main` 同步、工作区干净且无未跟踪文件。
2. 当前入库质量代码（`02fc348`）与交接文档（`d282b79` 及状态更新提交）均已提交推送，不需要重复提交；先向用户确认下一阶段做哪项功能，在明确预览并确认前不要改代码或改交接文档。
3. 测试现状：两模块全量 `mvn -B test` 已于 2026-12-16 15:32 通过（46/46）；如需重跑 targeted 测试（需 Maven/Java 环境）：
   ```bash
   cd iot-platform
   mvn -q -Dtest=IngestDeviceRegistryTest,IngestMessageValidatorTest,IngestQualityMonitorTest,DataSubscriberTest,PointValueValidatorTest,TaskCoverageValidatorTest test
   ```
   如需重跑全量：分别在 `iot-platform`、`modbus-driver` 执行 `mvn -B test`；先确认本地 MySQL/EMQX 可用（上下文测试会真实连接），并知晓 8080 上非本项目服务会让驱动上下文测试记录拉取配置失败的 WARN（不影响通过，见 9.1 第 11 条）。
4. 若继续当前话题，可先检查是否需要补跑 E2E（要记住重建临时 MQTT helper、测试后清理），并注意当前 DB 保留原配置与旧历史行。
5. 保持所有约束：先预览再改、敏感文件不提交、禁止 `docker compose down -v` / 删除数据卷、不要操作无关容器（含 8080 上的 TomShopApplication 与 `docker-*` 容器）、Windows 进程用真实 PID + `taskkill //F //PID`、Git Bash 不要直接 `curl -d` 中文 JSON。

---

## 精简版交接包（≤800字）

项目 `C:\Users\29307\Desktop\iot-project`。仓库 `https://github.com/changmenhaihu/IOT_lhy`，`main`，代码提交 `02fc348`（新增入库质量检查），交接文档提交 `d282b79`（新增迁移交接文档），之后为本次文档状态更新提交（只改本文件，SHA 见 `git log -1`）；均推送并同步 `origin/main`，工作区干净。

已提交入库质量检查（校验、注册表快照/事件刷新/负缓存、监控节流汇总、`iot.ingest.quality`）；拒绝数据不入队不写库不进死信；未改 `sql/`、驱动。交接文档 `MIGRATION_HANDOFF_v1.md` 已入库。

约束：改代码/改文档/提交前先预览并获确认；不提交 `.env`、本地 `application.yaml`/`application.yml`、`data/dead-letter/`、`iot-code.jpg`；不覆盖本地配置；不删 MySQL 卷、不 `docker compose down -v`；不动无关 `docker-*` 容器；Windows 停 Java 用真实 PID `taskkill //F //PID`；Git Bash 不用中文 `curl -d` JSON。

状态：全量 `mvn -B test` 46/46 通过（2026-12-16 15:32；iot-platform 34 含 contextLoads，modbus-driver 12 含 contextLoads）；targeted 33 个通过；E2E 覆盖主要拒绝原因、生命周期与节流，临时数据已清理、无死信；项目容器运行中，8081 空闲，8080 为无关 TomShopApplication；DB 保留 sim-01/value 与任务 1；`REGISTRY_UNAVAILABLE` 仅单测覆盖。

下一步：只读 `git status/log`（预期工作区干净），不重复提交；确认下一阶段（指令 ACK/WebSocket/JWT+审计/死信重放/CI 等），先预览再实现。
