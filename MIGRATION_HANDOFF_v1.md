# 迁移交接文档 v1

> 生成/保存时间：2026-12-16  
> 状态更新（2026-12-17，CI 阶段）：已新增 GitHub Actions CI，提交为 `fe3f0f399b94d4d4e371055751cd21c776037671`（短 SHA `fe3f0f3`，提交说明“新增 GitHub Actions CI”），包含 `.github/workflows/ci.yml` 与 `README.md`；本地按 CI 同命令 `mvn -B -ntp test` 验证两模块 35+13=48 通过（见 6.2.1）；推送后 GitHub Actions 首轮运行（run `50011812148`）已通过：`test (modbus-driver)` 36s、`test (iot-platform)` 56s，日志确认 13+35 个测试全部通过。第一次文档状态更新作为独立提交位于 `fe3f0f3` 之后（`f54bacd`，已推送 `09a2153..f54bacd`）；随后补充记录 CI 首跑结果，作为第二次独立文档提交（完整 SHA 以 `git log -1` 为准）。  
> 历史状态更新（2026-12-17，Testcontainers 阶段）：Testcontainers 测试基础设施已提交为 `a00348110375c0ddcd23b21d6e46a1b60792e999`（短 SHA `a003481`，提交说明“新增 Testcontainers 测试基础设施”）；两个模块全量 `mvn -B test` 连续两轮通过，每轮合计 48/48（见 6.2.1）。当时文档状态更新提交为 `09a2153`（`更新迁移交接文档至最新状态`）。  
> 历史状态更新（2026-12-16 15:32）：交接文档 `MIGRATION_HANDOFF_v1.md` 已按用户要求提交为 `d282b79691087160d1c1d926f52e03b7c1219570`（短 SHA `d282b79`，提交说明“新增迁移交接文档”）并推送到 `origin/main`；随后执行两个模块全量 `mvn -B test`，46 个测试全部通过（见 6.2.2）。  
> 历史状态更新（2026-12-16 15:31）：入库质量检查代码已由用户审阅，提交为 `02fc348043d536e1b01fe37b8789fd16e3eadbb6`（短 SHA `02fc348`，提交说明“新增入库质量检查”）并推送到 `origin/main`。  
> 标注约定：【代码事实】来自仓库/运行环境；【对话意图】来自此前对话或经预览确认的方案；【不确定】无法由现有证据确认；【缺失】当前没有保留原文或文件。

## 0. 项目/任务一句话

【代码事实】这是一个 Java 17 + Spring Boot 3.3.5 的工业物联网实践项目 `IOT_lhy`：`modbus-driver` 通过 Modbus TCP 采集设备数据并发布到 EMQX MQTT，`iot-platform` 订阅报文、执行入库质量校验并批量写入 MySQL，同时提供设备/点位/任务管理、历史查询和控制指令接口。当前阶段为 GitHub Actions CI（提交 `fe3f0f3`）：新增 `.github/workflows/ci.yml`，在 `ubuntu-latest` 上以矩阵并行运行 `iot-platform` 与 `modbus-driver` 的 `mvn -B -ntp test`（Temurin 17 + Maven 缓存），本地按同命令验证 48/48 通过（见 6.2.1），推送后 GitHub Actions 首轮运行（run `50011812148`）已确认通过（两个矩阵 job 成功，iot-platform 35、modbus-driver 13）。此前 Testcontainers 测试基础设施（`a003481`）、入库质量检查（`02fc348`）与交接文档（`d282b79`、`726ea02`、`09a2153`）均已完成并推送。下一阶段按讨论顺序建议为接口安全（Spring Security + JWT + RBAC + 过滤器 + 审计接口），等待用户确认。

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
  - GitHub Actions CI 工作流（已提交于 `fe3f0f3`）。

### 1.2 上一阶段范围（入库质量检查，已通过预览确认并已实现）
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

### 1.3 上一阶段范围（Testcontainers 测试基础设施，已通过预览确认并已实现）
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

### 1.4 当前阶段范围（GitHub Actions CI，已通过预览确认并已实现）
【对话意图】用户说“下一步进行 ci”；助手给出 CI 方案预览后，用户回复“实验并验证后直接提交推送，同时更新交接文档”。批准的范围包括：
- 新增 `.github/workflows/ci.yml`（唯一新增文件）：push 到 `main`、PR 到 `main`、`workflow_dispatch` 触发；在 `ubuntu-latest` 上以矩阵并行运行 `iot-platform` 与 `modbus-driver` 两个模块；
- Temurin 17 + `actions/setup-java@v4` Maven 缓存（`cache-dependency-path: '**/pom.xml'`）；每个矩阵 job 在各自模块目录执行 `mvn -B -ntp test`；
- 失败时用 `actions/upload-artifact@v4` 上传 `${{ matrix.module }}/target/surefire-reports/`；
- `permissions: contents: read`、同分支并发取消（`concurrency` + `cancel-in-progress: true`）、`timeout-minutes: 20`、`fail-fast: false`；
- README 顶部增加 CI 徽章，更新已知限制与路线图（拆出“GitHub Actions CI”已完成项与“完整业务集成测试”待办项）；
- 不修改生产代码、两个 `pom.xml`、`sql/`、`docker-compose.yaml`、本地配置；交接文档同步更新。

### 1.5 后续方向与推荐顺序（尚未实施）
【对话意图】用户在“探讨下一步做什么”时提出候选方向：Testcontainers、CI、OpenAPI 接口文档、接口安全校验（安全框架 + JWT + RBAC + 过滤器 + 审计接口）、心跳/MQTT 遗嘱在线离线检测、指令生命周期 ACK。助手建议顺序为：Testcontainers → GitHub Actions CI → 接口安全（Spring Security + JWT + RBAC + 过滤器 + 审计接口）→ 设备在线/离线（心跳 + MQTT LWT，LWT 只覆盖驱动进程，设备级在线需驱动上报状态）→ 指令 ACK 生命周期 → OpenAPI；ACK 可在在线/离线之后做，但不应强依赖在线状态。Testcontainers（`a003481`）与 GitHub Actions CI（`fe3f0f3`）均已完成；下一阶段建议为接口安全，等待用户确认。
其他此前讨论：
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

## 3. 技术栈、依赖与运行环境

### 3.1 当前机器环境（2026-12-17 文档更新时核对）
- OS：Windows 11，Git Bash shell 环境。
- Java：OpenJDK `21.0.11`（Temurin 21.0.11+10-LTS）；两个 `pom.xml` 的编译目标均为 Java `17`。
- Maven：Apache Maven `3.9.16`，Maven home `G:\projects\develop\apache-maven-3.9.16`，默认 locale `zh_CN`，platform encoding UTF-8。
- Docker（CI 阶段本地验证时核对，2026-12-17 16:33 前后）：Docker Desktop 已运行，Docker Server `29.8.0`；`docker ps` 显示项目容器 `my-mysql`（`mysql:8.0`）、`my-emqx`（`emqx/emqx:latest`）、`my-modbus-sim`（`oitc/modbus-server:latest`）运行中（Up 约 33 分钟）；另有无关的 `docker-nginx-1`、`docker-worker-1`、`docker-api-1` 等 dify 容器运行中，不应操作。本地监听端口：`3307` 监听（Docker 映射），`8080`、`8081`、`1883` 未见 Windows 监听。
- 历史：Testcontainers 阶段文档更新时（2026-12-17 下午早些时候）曾核对到 Docker Desktop 未运行；随后用户重新启动，CI 验证时已恢复。
- 镜像/版本：Testcontainers 阶段拉取了 `testcontainers/ryuk:0.12.0` 与 `emqx/emqx:6.3.3`；本地 `my-emqx` 版本经 `docker exec my-emqx sh -c "emqx ctl status ..."` 确认为 `6.3.3`。测试过程未操作项目容器（测试使用独立随机端口容器）。
- Python 3.13 曾用于临时脚本，但缺少 `paho.mqtt.client` 与 `yaml`（PyYAML）模块；CI 的 `ci.yml` 本地语法校验改用 SnakeYAML 2.2 jar + `java` 单文件程序解析（`YAML_OK`）。
- 提交/推送/写交接文档操作未改变 Docker 容器状态。

### 3.2 Maven 依赖
【代码事实】`iot-platform/pom.xml`：
- parent：`org.springframework.boot:spring-boot-starter-parent:3.3.5`
- Java：`<java.version>17</java.version>`
- 属性：`<testcontainers.version>1.21.4</testcontainers.version>`（覆盖 Boot 3.3.5 默认管理的 1.19.8；注释：`Docker 29 要求 API >= 1.40，Boot 3.3.5 默认的 1.19.8 客户端过旧`）
- 依赖：
  - `spring-boot-starter-jdbc`
  - `spring-boot-starter-web`
  - `spring-boot-starter-validation`
  - `com.mysql:mysql-connector-j`（runtime，版本由 Spring Boot 管理）
  - `spring-boot-starter-test`（test）
  - `org.springframework.boot:spring-boot-testcontainers`（test）
  - `org.testcontainers:junit-jupiter`（test，版本由 `testcontainers.version` 管理）
  - `org.testcontainers:mysql`（test）
  - `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5`
  - `com.baomidou:mybatis-plus-spring-boot3-starter:3.5.9`
  - `org.projectlombok:lombok`（optional）
- build：`<testResources>` 在 `src/test/resources` 之外，把 `${project.basedir}/../sql` 复制到测试 classpath 的 `db/`（容器初始化复用仓库 SQL）。

`modbus-driver/pom.xml`：
- parent：Spring Boot `3.3.5`，Java `17`
- 属性：`<testcontainers.version>1.21.4</testcontainers.version>`（同上）
- 依赖：
  - `spring-boot-starter`
  - `spring-web`
  - `spring-boot-starter-json`
  - `spring-boot-starter-test`（test）
  - `org.springframework.boot:spring-boot-testcontainers`（test）
  - `org.testcontainers:junit-jupiter`（test）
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
- 当前 HEAD：本次 CI 阶段第二次文档补充提交（记录 Actions 首跑通过结果，只改 `MIGRATION_HANDOFF_v1.md`），完整 SHA 以 `git log -1` 为准；
- 其下为 CI 阶段第一次文档状态更新提交：`f54bacdfd7285706929ae641401fe21483cce1cd`（短 SHA `f54bacd`），提交说明：`更新迁移交接文档至最新状态`（只改 `MIGRATION_HANDOFF_v1.md`）；
- 再往下为 CI 代码提交：`fe3f0f399b94d4d4e371055751cd21c776037671`（短 SHA `fe3f0f3`），提交说明：`新增 GitHub Actions CI`（2 个文件：`.github/workflows/ci.yml` 新增、`README.md` 修改）；
  - 再往前为 Testcontainers 代码提交 `a00348110375c0ddcd23b21d6e46a1b60792e999`（`新增 Testcontainers 测试基础设施`）、文档提交 `09a2153`（`更新迁移交接文档至最新状态`）、`726ea02`（`更新迁移交接文档至最新状态`）、`d282b79691087160d1c1d926f52e03b7c1219570`（`新增迁移交接文档`）、`02fc348043d536e1b01fe37b8789fd16e3eadbb6`（`新增入库质量检查`）。
- 推送结果（本次 CI 阶段）：
  - 第一次推送：`09a2153..f54bacd main -> main`（一并推送 CI 代码提交 `fe3f0f3` 与第一次文档状态更新提交 `f54bacd`）；
  - 第二次推送（记录 Actions 首跑结果）：`f54bacd..<本次文档提交> main -> main`（仅本次文档提交）；推送后 `git rev-list --left-right --count origin/main...HEAD` 预期输出 `0 0`，本地 `main` 与 `origin/main` 同步。
- 历史推送结果：`726ea02..09a2153 main -> main`（Testcontainers 提交 + 文档更新）；`d282b79..726ea02 main -> main`（更新交接文档）；`02fc348..d282b79 main -> main`（交接文档）；`ebc09ea..02fc348 main -> main`（入库质量代码）。
- 工作区状态：
  - 已跟踪文件无未提交修改，无未跟踪文件；`MIGRATION_HANDOFF_v1.md` 已纳入 Git 跟踪。
- 最近提交记录：
  - （本次文档补充提交：仅修改 `MIGRATION_HANDOFF_v1.md`，SHA 以 `git log -1` 为准）
  - `f54bacdfd7285706929ae641401fe21483cce1cd` `更新迁移交接文档至最新状态`（CI 阶段第一次文档更新）
  - `fe3f0f399b94d4d4e371055751cd21c776037671` `新增 GitHub Actions CI`
  - `09a2153eb20d03d301ba8d1e353ac79bf6c64c04` `更新迁移交接文档至最新状态`
  - `a00348110375c0ddcd23b21d6e46a1b60792e999` `新增 Testcontainers 测试基础设施`
  - `726ea02` `更新迁移交接文档至最新状态`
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

## 5. 关键文件、目录、入口、配置

### 5.1 项目结构
```text
C:\Users\29307\Desktop\iot-project\
├── .env                    # 本地环境变量，Git 忽略，内容未读取
├── .env.example            # MYSQL_ROOT_PASSWORD=123456
├── .github/
│   └── workflows/
│       └── ci.yml          # GitHub Actions CI（已提交并推送：fe3f0f3）
├── .gitignore
├── README.md               # 已加 CI 徽章、更新限制与路线图
├── MIGRATION_HANDOFF_v1.md # 本交接文档（已提交并推送：d282b79、726ea02；本次状态更新另提交）
├── docker-compose.yaml
├── sql/
│   ├── schema.sql          # 建库 + device_data 旧表结构
│   └── 02_device_task.sql  # device / device_point / collection_task + 旧表迁移 + 种子数据
├── iot-platform/
│   ├── pom.xml
│   ├── src/main/java/org/lhy/iotplatform/...
│   ├── src/main/resources/application.example.yaml
│   ├── src/main/resources/application.yaml   # 本地配置，Git 忽略
│   ├── src/test/java/org/lhy/iotplatform/...
│   ├── src/test/java/org/lhy/iotplatform/support/AbstractIntegrationTest.java
│   └── src/test/resources/application-test.yaml
└── modbus-driver/
    ├── pom.xml
    ├── src/main/java/org/lhy/modbusdriver/...
    ├── src/main/resources/application.example.yaml / application.yaml（后者 Git 忽略）
    ├── src/test/java/org/lhy/modbusdriver/support/AbstractIntegrationTest.java
    └── src/test/resources/application-test.yaml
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

### 5.6 测试基础设施（`a003481`，Testcontainers）
- `iot-platform/src/test/java/org/lhy/iotplatform/support/AbstractIntegrationTest.java`
  - `@SpringBootTest` + `@ActiveProfiles("test")`；子类 `IotPlatformApplicationTests` 继承。
  - 静态单例容器（测试类加载时 `static { MYSQL.start(); EMQX.start(); }`）：
    - `MYSQL`：`MySQLContainer`，`mysql:8.0`，库 `iot_platform`，用户名/密码 `test`/`test`，`TZ=Asia/Shanghai`；用 `MountableFile.forClasspathResource("db/schema.sql")` → `/docker-entrypoint-initdb.d/01_schema.sql`、`db/02_device_task.sql` → `/docker-entrypoint-initdb.d/02_device_task.sql` 初始化（不用 `withInitScript`，原因见 9.1）。
    - `EMQX`：`GenericContainer`，`emqx/emqx:6.3.3`，暴露 1883，`Wait.forListeningPorts(1883)`，启动超时 90 秒。
  - `@DynamicPropertySource` 注入：
    - `spring.datasource.url` = `jdbc:mysql://<host>:<随机映射端口>/iot_platform?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true`
    - `spring.datasource.username/password` 来自容器
    - `iot.mqtt.broker-url` = `tcp://<host>:<随机映射端口>`
  - `IotPlatformApplicationTests`：`contextLoads()` + `testcontainersProvideDatabaseAndBroker()`，断言数据源 URL 含随机映射端口且不含 `:3307/`、`device`/`device_point`/`collection_task` 种子数据存在（`sim-01` 启用、点位 `value`、任务 1 条）、MQTT URL 等于容器地址且映射端口 ≠ 1883。
- `iot-platform/src/test/resources/application-test.yaml`
  - 完整测试配置（`spring.application.name: iot-platform`、占位 datasource `127.0.0.1:3306` 与 MQTT `tcp://127.0.0.1:1883`，运行时被 `@DynamicPropertySource` 覆盖）；
  - `mybatis-plus.configuration.map-underscore-to-camel-case: true`、`log-impl: NoLoggingImpl`；
  - `iot.mqtt`：`subscriber-client-id: iot-platform-test-sub`、`publisher-client-id-prefix: iot-platform-test-pub-`、`data-topic: device/+/data`、`qos: 1`；
  - `iot.ingest`：`batch-size: 100`、`flush-interval-ms: 500`、`retry-base-backoff-ms: 1000`、`retry-max-backoff-ms: 30000`、`record-max-attempts: 3`、`queue-capacity: 10000`、`dead-letter-dir: target/test-dead-letter`；
  - `iot.ingest.quality`：`refresh-interval-ms: 30000`、`negative-cache-ttl-ms: 5000`、`summary-interval-ms: 60000`。
- `modbus-driver/src/test/java/org/lhy/modbusdriver/support/AbstractIntegrationTest.java`
  - `@SpringBootTest` + `@ActiveProfiles("test")`；
  - 静态 `EMQX`（`emqx/emqx:6.3.3`，同平台侧）；静态 `HttpServer` 配置桩绑定 `127.0.0.1:0`（随机端口），`/api/collector/config` 返回 `{"version":"test-empty","generatedAt":"2026-12-16T00:00:00Z","devices":[]}`，每次请求 `CONFIG_REQUEST_COUNT` 自增；
  - `@DynamicPropertySource` 注入 `iot.mqtt.broker-url` 与 `iot.collector.config-url=http://127.0.0.1:<随机端口>/api/collector/config`；
  - `ModbusDriverApplicationTests`：`contextLoads()` + `testcontainersProvideBrokerAndConfigStub()`，断言 broker URL 等于容器地址且映射端口 ≠ 1883、config URL 为配置桩地址且不含 `8080`、`CONFIG_REQUEST_COUNT >= 1`、`taskRegistry.findPoint("sim-01", "value") == null`。
- `modbus-driver/src/test/resources/application-test.yaml`
  - `spring.application.name: modbus-driver`；`iot.collector.config-url: http://127.0.0.1:18080/api/collector/config`（占位，运行时被覆盖）、`refresh-interval-ms: 300000`、`request-timeout-ms: 3000`、`device-lock-wait-ms: 1000`、`scheduler-pool-size: 4`、`shutdown-join-timeout-ms: 6000`、`reconnect-base-backoff-ms: 1000`、`reconnect-max-backoff-ms: 30000`；`iot.mqtt.broker-url: tcp://127.0.0.1:1883`（占位）、`client-id: modbus-driver-test`、`qos: 1`。
- 构建与清理：
  - `iot-platform/pom.xml` 的 `<testResources>` 把 `${project.basedir}/../sql` 复制到 `target/test-classes/db/`（已核对含 `schema.sql`、`02_device_task.sql`）；
  - 测试不改动本地库、`iot-platform/data`、死信目录；运行后未生成 `iot-platform/data` 或 `target/test-dead-letter`；
  - 容器使用随机映射端口（例如平台 MySQL `2531`、平台 EMQX `2608`、驱动 EMQX `2644`），与 Compose 端口/命名卷互不影响；
  - 容器由 Testcontainers Ryuk 清理，Maven 退出后数秒内可能仍可见，约 10 秒内自动消失，不要手工删除。

### 5.7 GitHub Actions CI（`fe3f0f3`）
- 文件：`.github/workflows/ci.yml`（45 行）。
- 触发：`push` 到 `main`、`pull_request` 到 `main`、`workflow_dispatch`；不设路径过滤（文档提交也会触发）。
- 权限与并发：`permissions: contents: read`；`concurrency: group: ci-${{ github.workflow }}-${{ github.ref }}, cancel-in-progress: true`。
- Job：`test`，显示名 `test (${{ matrix.module }})`，`runs-on: ubuntu-latest`，`timeout-minutes: 20`，`strategy.fail-fast: false`，矩阵 `module: [iot-platform, modbus-driver]`；`defaults.run.working-directory: ${{ matrix.module }}`。
- Steps：
  1. `actions/checkout@v4`；
  2. `actions/setup-java@v4`：`distribution: temurin`、`java-version: '17'`、`cache: maven`、`cache-dependency-path: '**/pom.xml'`；
  3. `Run tests`：`mvn -B -ntp test`；
  4. `Upload surefire reports`：仅 `if: failure()`，`actions/upload-artifact@v4`，`name: surefire-${{ matrix.module }}`，`path: ${{ matrix.module }}/target/surefire-reports/`，`if-no-files-found: ignore`。
- 设计理由：`ubuntu-latest` 预装 Docker，Testcontainers 可直接启动 MySQL / EMQX，无需 service 容器或本地 Compose；JDK 17 与两个 `pom.xml` 的 `java.version=17` 一致；矩阵并行且互不掩盖失败；失败时保留 Surefire 报告便于排查；未引入 Maven Wrapper（沿用 runner 预装 Maven）。
- README 变更：标题下新增 CI 徽章（`badge.svg` 指向 `actions/workflows/ci.yml`）；“已知限制”改为“已配置 GitHub Actions CI 自动运行两模块测试，但仍缺少……业务集成测试”；路线图拆为 `[x] GitHub Actions CI：push / PR 自动运行两模块测试` 与 `[ ] 完整业务集成测试`。
- 首轮运行结果（推送后通过 `gh run watch 50011812148` 观察）：run `50011812148`，workflow `CI`，event `push`，分支 `main`，head 提交 `f54bacd`（更新迁移交接文档至最新状态），触发时间 `2026-12-17T08:36:45Z`，总耗时约 1m11s，结论 `success`。
  - job `test (modbus-driver)`（ID `154163041747`）36s 成功；`Run tests` 日志 `Tests run: 13, Failures: 0, Errors: 0, Skipped: 0`、`BUILD SUCCESS`、`应用采集配置 version=test-empty devices=0 tasks=0 skipped=0`。
  - job `test (iot-platform)`（ID `154163042397`）56s 成功；`Run tests` 日志 `Tests run: 35, Failures: 0, Errors: 0, Skipped: 0`、`BUILD SUCCESS`、`Container is started (JDBC URL: jdbc:mysql://localhost:32769/iot_platform)`。
  - 两个 job 的 `Upload surefire reports` 步骤均因成功而跳过（设计为仅 `if: failure()` 执行）。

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

#### 6.2.1 全量测试（2026-12-17 最新结果，Testcontainers 自包含）
执行命令：
- 最新一轮（CI 同命令验证，2026-12-17 16:33）：两个模块各自 `mvn -B -ntp test`；
- 此前两轮（Testcontainers 提交后，2026-12-17 12:28:10~12:28:52 报告）：两个模块各自 `mvn -B test`。
```bash
cd "/c/Users/29307/Desktop/iot-project/iot-platform" && mvn -B -ntp test
cd "/c/Users/29307/Desktop/iot-project/modbus-driver" && mvn -B -ntp test
```
前提：Docker Desktop 正在运行；不需要手动启动/初始化本地 MySQL 或 EMQX，不读取本地 `application.yaml`。
结果：最新一轮两个模块均 `BUILD SUCCESS`（EXIT=0），合计 **48 个测试，0 失败、0 错误、0 跳过**（iot-platform 35、modbus-driver 13）；此前两轮同样每轮 48/48。最新一轮日志在 `/tmp/ci-platform.log`、`/tmp/ci-driver.log`，更早两轮日志在 `/tmp/tc-platform.log`、`/tmp/tc-driver.log`、`/tmp/tc-platform-2.log`、`/tmp/tc-driver-2.log`、`/tmp/tc-platform-app.log`（均为临时文件，不属于仓库）。当前 `target/surefire-reports/` 为 16:33 轮结果（报告时间 2026-12-17 16:33:14~16:33:52）。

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

#### 6.2.2 历史记录：全量测试（2026-12-16 15:32，本地基础设施依赖，已被 6.2.1 取代）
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

#### 6.2.3 历史记录：入库质量阶段 targeted 单元测试（2026-12-16 提交前执行）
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

说明：上述 33 个测试已包含在 6.2.2 的 46 个全量结果和 6.2.1 的 48 个全量结果中；`IotPlatformApplicationTests` 的旧报告（2026-12-14 15:24:09）已被后续全量运行覆盖。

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
# 结果：f54bacd..<本次文档提交>  main -> main（仅第二次文档提交）
```

## 7. 当前状态：能运行什么、不能运行什么、已知报错

### 7.1 当前运行状态（2026-12-17 CI 阶段，文档更新时核对）
- 代码仓库：本次文档状态更新提交（只改本文件）位于 `fe3f0f3`（`新增 GitHub Actions CI`）之上；`origin/main` 同步；已跟踪文件无未提交修改，无未跟踪文件，工作区干净。
- Docker：Docker Desktop 已运行（Server `29.8.0`）；`docker ps` 显示项目容器 `my-mysql`、`my-emqx`、`my-modbus-sim` 运行中（Up 约 33 分钟），另有无关 dify 容器（`docker-nginx-1`、`docker-worker-1`、`docker-api-1` 等）运行中，不要操作。
- 端口：`3307` 监听（Docker MySQL 映射）；`8080`、`8081`、`1883` 未见 Windows 监听。历史上 2026-12-16 8080 曾由无关项目 `TomShopApplication` 占用并返回 401，该问题已通过驱动测试配置桩消除。
- 临时平台（8081）/临时驱动/PID 文件：无运行中的本项目临时进程。
- 最新测试：2026-12-17 16:33 两个模块按 CI 同命令 `mvn -B -ntp test` 均 `BUILD SUCCESS`（48/48）；工作区未生成 `iot-platform/data`、`iot-platform/target/test-dead-letter`；日志在 `/tmp/ci-platform.log`、`/tmp/ci-driver.log`（临时文件，不属于仓库）。
- GitHub Actions：推送 `f54bacd` 后已触发首轮运行并**通过**：run `50011812148`（workflow `CI`，event `push`，`main`，触发时间 `2026-12-17T08:36:45Z`，总耗时约 1m11s）；job `test (modbus-driver)` 36s 通过（13 个测试），job `test (iot-platform)` 56s 通过（35 个测试）；日志可见平台容器 `JDBC URL: jdbc:mysql://localhost:32769/iot_platform`、驱动 `应用采集配置 version=test-empty devices=0 tasks=0 skipped=0`；两个 job 的 `Run tests` 均成功，`Upload surefire reports` 按设计因成功而跳过。README CI 徽章已生效。
- 当前没有正在运行的已知报错；Testcontainers 阶段踩坑见第 9 节。

### 7.2 当前数据库状态（最近一次核对为 2026-12-16 停写前只读查询；2026-12-17 CI 阶段未再查询）
该阶段未改动本地数据库；Testcontainers 测试使用独立临时 MySQL 容器，不写入本地库。2026-12-17 CI 验证时 `my-mysql` 容器运行中，但未对本地库做查询。最近一次核对状态：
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
- Testcontainers 阶段出现过的失败（Testcontainers 1.19.8 与 Docker 29 不兼容、`withInitScript` 多脚本只执行最后一个）均已解决，详见 9.1；属于已解决的历史问题，不是当前缺陷。
- 更早历史失败/报错详见第 9 节；其中 `curl` 发送中文 JSON 返回 400、`quantity` 列不存在、`ls data/dead-letter` 目录不存在均为已解决/预期情况，不是当前代码缺陷。
- CI 阶段本地未发现新报错；`ci.yml` YAML 解析通过，两模块按 CI 同命令本地测试通过。
- 环境提示：Docker Desktop 曾处于未运行状态，此时运行 `mvn test` 会因 Testcontainers 无法连接 Docker 而失败；CI 阶段验证时已恢复运行。GitHub Actions 首轮（run `50011812148`）已通过。

## 8. 已确认事实与关键决策

### 8.1 已确认代码事实
- 【代码事实】`DataSubscriber` 从主题提取 `topicDeviceId` 后调用 `DeviceDataService.onMessage(String topicDeviceId, String json)`。
- 【代码事实】`DeviceDataServiceImpl.onMessage` 在入队前调用 `IngestMessageValidator`；拒绝只调 `IngestQualityMonitor.recordRejected` 并返回，不入队、不写 DB、不写死信；通过才计数并入队。
- 【代码事实】校验覆盖：JSON 合法性、非空 `deviceId`、主题/报文 `deviceId` 一致、设备存在且启用、点位存在且启用；缺失/空白 `pointKey` 为 `value`。
- 【代码事实】`IngestDeviceRegistry` 使用不可变 `volatile Snapshot`，读路径 `check()` 不查 DB；启动刷新、30 秒调度刷新、管理接口提交后事件刷新；快照未命中才回源 DB；TTL 5s 负缓存，最多 10,000 条，刷新或溢出清空；回源异常 fail-closed 返回 `REGISTRY_UNAVAILABLE` 且不缓存。
- 【代码事实】设备/点位增删改的实际方法发布 `DeviceConfigChangedEvent`，任务增删改不发布；`@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)` 触发刷新。
- 【代码事实】`IngestQualityMonitor` 按原因计数；WARN 60 秒节流，输出 `suppressed`；汇总 60 秒间隔按增量输出，空闲不输出。
- 【代码事实】平台侧控制校验链路：设备启用 → 点位启用 → `writable=true` → `TaskCoverageValidator` → `PointValueValidator` → MQTT 发布；当前无执行 ACK。
- 【代码事实】入库质量阶段没有修改 `sql/` 与 `modbus-driver/`，提交 `02fc348` 共 17 个文件（平台侧、测试、README、示例配置）。
- 【代码事实】Testcontainers 阶段（`a003481`）只修改/新增测试相关文件、两个 `pom.xml` 与 `README.md`，共 9 个文件（5 修改 + 4 新增）；未修改生产代码、`sql/`、`docker-compose.yaml`、本地配置。
- 【代码事实】CI 阶段（`fe3f0f3`）只新增 `.github/workflows/ci.yml` 并修改 `README.md`，共 2 个文件（50 insertions / 2 deletions）；未修改生产代码、`pom.xml`、`sql/`、`docker-compose.yaml`、本地配置。
- 【代码事实】当前仓库状态（CI 提交 + 本地验证 + 本次文档更新后）：
  - `f54bacdfd7285706929ae641401fe21483cce1cd`（`更新迁移交接文档至最新状态`，CI 阶段第一次文档更新）与 `fe3f0f399b94d4d4e371055751cd21c776037671`（`新增 GitHub Actions CI`）位于 `09a2153`（`更新迁移交接文档至最新状态`）之上，再往前为 `a003481`（`新增 Testcontainers 测试基础设施`）、`726ea02`、`d282b79`、`02fc348`；随后第二次文档补充提交记录 Actions 首跑结果，`HEAD` 完整 SHA 以 `git log -1` 为准；
  - 交接文档 `MIGRATION_HANDOFF_v1.md` 已纳入 Git 跟踪，工作区干净、无未跟踪文件；
  - 两个模块全量测试最新一轮（2026-12-17 16:33，CI 同命令 `mvn -B -ntp test`）通过 48/48（iot-platform 35、modbus-driver 13）；更早两轮 `mvn -B test` 同样 48/48；详见 6.2.1；
  - 当前 Docker Desktop 已运行（Server 29.8.0），项目容器 `my-mysql`、`my-emqx`、`my-modbus-sim` 运行中；`3307` 监听，`8080/8081/1883` 未见 Windows 监听；本地数据库保留原始 `sim-01/value` 配置、任务 1，临时 `verify-temp` 已删除，未留死信目录；
  - GitHub Actions 首轮运行（run `50011812148`）已通过：`test (iot-platform)` 56s/35 测试、`test (modbus-driver)` 36s/13 测试，日志均 `BUILD SUCCESS`。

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
- **先做 Testcontainers 再考虑 CI/后续集成测试**（用户选中“从 Testcontainers 开始”）：让上下文测试不依赖本机 MySQL/EMQX 和 8080 状态，为后面的 CI 与 ACK/安全集成测试打基础。
- **Testcontainers 版本覆盖为 1.21.4**：Spring Boot 3.3.5 默认管理 1.19.8，与 Docker 29（最低 API 1.40）不兼容；在两个 `pom.xml` 用 `<testcontainers.version>1.21.4</testcontainers.version>` 覆盖，不升级 Spring Boot。
- **SQL 脚本通过 `/docker-entrypoint-initdb.d/` 初始化**：`withInitScript` 多次调用只执行最后一个脚本导致 `device_data` 表不存在；改为 `MountableFile` 分别复制为 `01_schema.sql`、`02_device_task.sql`，并用 Maven `<testResources>` 把仓库 `sql/` 复制到测试 classpath 的 `db/`，复用同一份脚本。
- **测试配置副本命名为 `application-test.yaml`**：`.gitignore` 忽略 `**/application.yaml` 与 `**/application.yml`，命名成 `application-test.yaml` 才能入库且不影响本地配置。
- **EMQX 镜像固定为 `emqx/emqx:6.3.3`**：与本机 `my-emqx` 实际版本一致，避免 `latest` 漂移；只暴露 1883 并等待端口就绪，不映射 Dashboard 端口。
- **驱动上下文测试使用 JDK `HttpServer` 配置桩**：绑定 `127.0.0.1:0` 返回空 `CollectorConfigResponse`，避免访问被无关项目占用的 8080；可断言请求计数 ≥ 1，证明驱动确实拉取了配置。
- **静态单例容器 + 随机端口 + Ryuk**：每个测试 JVM 只启动一次容器；不映射固定端口、不使用 Compose 命名卷，因此与本地基础设施并行不冲突；清理交给 Ryuk，不手工 `docker rm`。
- **CI 平台选 GitHub Actions + `ubuntu-latest`**：仓库托管在 GitHub；Linux runner 预装 Docker，可直接运行 Testcontainers（MySQL / EMQX），无需 service 容器、Compose 或 Windows runner。
- **CI 使用 Temurin 17 而非本机 21**：与 `pom.xml` 的 `java.version=17` 一致，验证声明的编译/运行目标。
- **CI 采用两模块矩阵**：`iot-platform` 与 `modbus-driver` 并行、`fail-fast: false`，状态检查清晰（`test (iot-platform)` / `test (modbus-driver)`），每个 job 独立拉取/启动自己的测试容器。
- **CI 命令与本地一致**：`mvn -B -ntp test`，与 README 的测试命令及本地验证保持一致；不引入 Maven Wrapper 等额外文件。
- **CI 失败留证与防卡死**：失败时上传 `target/surefire-reports/` artifact；`timeout-minutes: 20` 防止容器启动卡住；`concurrency` 自动取消同分支旧运行；`permissions: contents: read` 最小权限。
- **CI 触发范围不设 paths 过滤**：push/PR 到 `main` 与手动触发都运行；文档提交也运行，成本低且避免“跳过导致状态不明”。
- **交接文档维护节奏（讨论中，尚未定论）**：用户提出“多轮对话后再生成交接文档，还是每轮对话后都更新交接文档”的讨论；此前惯例是每个阶段完成后由用户要求“更新交接文档并提交推送”，是否改为固定节奏需用户决定（见 11）。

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

### 9.2 禁区/不要重复的动作
- 未经预览和用户明确确认，不修改文件、不提交、不推送；用户已明确批准并完成 `02fc348`（入库质量代码）、`d282b79` 与 `726ea02`（交接文档）、`a003481`（Testcontainers 测试基础设施）、`09a2153`（Testcontainers 阶段文档更新）、`fe3f0f3`（CI）及本次 CI 阶段文档更新的提交推送，后续新改动（含对交接文档内容的修改）仍遵循先预览再确认。
- CI 阶段约束：只新增 `.github/workflows/ci.yml` 并小改 `README.md`；不改生产代码、两个 `pom.xml`、`sql/`、`docker-compose.yaml`、本地配置；不要把 `application-test.yaml` 或 `.env` 等混入提交。
- 不宣称 GitHub Actions 已跑绿：在推送后并实际看到 Actions 页面结果之前，只能说“工作流已提交、本地同命令验证通过”；不要把本地 `YAML_OK` 当作 GitHub Actions 运行成功。
- 不在未确认 `actions/*` 版本可用性的情况下随意升级/改动 action 版本；不往 workflow 中加入需要仓库 Secrets 的步骤（当前 CI 不需要任何 Secret）。
- Testcontainers 阶段约束：不改生产代码、不改 `sql/`、不改 `docker-compose.yaml`、不写 CI 配置、不动本地 `.env`/`application.yaml`、不动现有项目容器；不要把本地 `application.yaml` 复制/改名为 `application-test.yaml`。
- 不把 `**/application.yaml` 命名规则搞混：`application-test.yaml` 可以提交；本地 `application.yaml`/`application.yml` 仍禁止提交；不要改 `.gitignore` 让 `application.yaml` 可入库。
- 不在 Docker Desktop 未运行时反复重跑测试或误判为代码失败；不手工清理 Ryuk 管理的随机命名容器；不操作无关容器。
- 不把 Testcontainers 版本改回 1.19.8；不把 `withInitScript` 改回多次调用。
- 不把 Testcontainers 单元/上下文测试说成“完整业务集成测试”：目前只验证上下文启动、容器连接、种子数据、配置桩拉取；入库回退/死信、控制指令链路等业务集成测试尚未编写。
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
- `MIGRATION_HANDOFF_v1.md` 已按用户明确要求提交入库（`d282b79`、`726ea02`，本次状态更新另提交）；不要擅自把 `.env`、本地 `application.yaml`、死信目录、`iot-code.jpg` 等敏感/本地文件混入文档相关提交。

## 10. 待办事项（按优先级）

### P0：已完成 / 新会话先确认
1. **已完成：入库质量改动**
   - 用户已审阅，提交 `02fc348043d536e1b01fe37b8789fd16e3eadbb6`，已推送 `ebc09ea..02fc348 main -> main`；
   - 提交包含 17 个文件（6 修改 + 11 新增），未包含 `.env`、本地 `application.yaml`、死信目录或 `iot-code.jpg`。
2. **已完成：交接文档入库与多轮状态更新**
   - `MIGRATION_HANDOFF_v1.md` 提交为 `d282b79`（`新增迁移交接文档`，推送 `02fc348..d282b79`），随后更新为 `726ea02`（`更新迁移交接文档至最新状态`，推送 `d282b79..726ea02`），Testcontainers 阶段更新为 `09a2153`（推送 `726ea02..09a2153`）；
   - 本次（2026-12-17 CI 阶段）再次更新并提交，仅修改本文件，其 SHA 以 `git log -1` 为准，与 `fe3f0f3` 一并推送。
3. **已完成：Testcontainers 测试基础设施**
   - 用户预览确认后实施，提交 `a00348110375c0ddcd23b21d6e46a1b60792e999`（`新增 Testcontainers 测试基础设施`），9 个文件（5 修改 + 4 新增，283 insertions / 8 deletions）；
   - 不含生产代码、`sql/`、`docker-compose.yaml`、`.env`、本地配置等；详见 1.3、4.4、5.6。
4. **已完成：全量测试**
   - 2026-12-17 12:28 左右两个模块连续两轮全量 `mvn -B test` 均 `BUILD SUCCESS`，每轮 48/48（iot-platform 35、modbus-driver 13），0 失败/错误/跳过；
   - 2026-12-17 16:33 CI 阶段按 CI 同命令 `mvn -B -ntp test` 再验证一轮，两模块均 `BUILD SUCCESS`，48/48；详见 6.2.1；
   - 测试自包含，不写本地库、不生成死信。
5. **已完成：GitHub Actions CI**
   - 用户预览确认并授权“实验并验证后直接提交推送，同时更新交接文档”；
   - 提交 `fe3f0f399b94d4d4e371055751cd21c776037671`（`新增 GitHub Actions CI`），2 个文件（`.github/workflows/ci.yml` 新增 45 行、`README.md` 修改）；
   - 本地已完成 YAML 解析 + 同命令测试验证；推送后 GitHub Actions 首轮 run `50011812148` 已通过（两个矩阵 job 成功，35+13）。

### P1：下一阶段功能（等待用户选择，不得自行开工）
- 推荐下一项：**接口安全模块**（Spring Security + JWT + RBAC + 过滤器 + 审计接口）；此前用户意向把审计放在该阶段。
- 之后建议顺序：设备在线/离线（心跳 + MQTT LWT，LWT 只覆盖驱动进程，设备级在线需驱动上报状态）→ 指令生命周期 ACK（命令 ID、设备 ACK、超时重试/状态查询；可依赖在线/离线展示，但不应强依赖）→ OpenAPI 文档。
- 其他此前讨论的候选：WebSocket 实时看板/推送（含 30 秒配置刷新带来的控制空窗）；死信重放与管理接口；多驱动实例横向扩展放到更后面。
- 用户已明确完成 Testcontainers 与 CI，尚未确认接口安全；不得自行开工。

### P2：质量与工程化
- GitHub Actions 首轮已通过（run `50011812148`）；保持后续 push/PR 自动运行，如有失败按日志与 artifact 排查；
- 在 Testcontainers 基础上补业务集成测试：入库回退/死信写入与恢复、`REGISTRY_UNAVAILABLE`、负缓存过期刷新、控制指令发布链路等（当前测试仅覆盖上下文启动、容器连接、种子数据与配置桩）；
- 视需求补充 E2E 脚本化验证，避免手工 `/tmp` helper 与清理遗漏；
- 保持 README 与控制/质量行为同步；
- 检查并处理无关历史数据是否保留（先问用户，不能擅自删）；
- 交接文档已纳入 Git 管理；维护节奏（每阶段更新 vs 多轮后集中生成）待用户决定。

## 11. 开放问题/需要用户确认

1. **下一阶段做哪一项？** Testcontainers 与 GitHub Actions CI 均已完成；按讨论推荐下一项为接口安全（Spring Security + JWT + RBAC + 过滤器 + 审计接口），但用户尚未确认，不得自行开工。
2. **交接文档是否纳入仓库？** 已解决：用户明确要求提交并推送，文档已以 `d282b79`、`726ea02`、`09a2153` 入库，本次状态更新也随文档提交；后续是否继续在仓库中维护该文档由用户决定。
3. **审计归属**：用户曾问“审计放在 Springsecurity+JWT+过滤器阶段再加可以吗”，目前看是按用户意向挂到安全阶段，但仍建议作为新会话确认项【对话意向，未最终书面冻结】。
4. **30 秒配置刷新控制空窗**：用户提出“等封装 websoket 的时候来做”，是否作为下一阶段 WebSocket 范围的一部分，尚未最终确认。
5. **全量 `mvn test` 与 CI**：Testcontainers 已接入，CI 工作流已提交（`fe3f0f3`），本地三轮（两轮 `mvn -B test` + 一轮 `mvn -B -ntp test`）均 48/48；推送后 GitHub Actions 首轮 run `50011812148` 已通过（平台 job 56s/35 测试，驱动 job 36s/13 测试）。是否将全量测试/CI 作为提交前硬性要求尚未确认；Testcontainers 需要 Docker。
6. **历史数据保留策略**：当前 DB 还保留旧的 `sim-01/humidity`、`sim-02/temperature` 及 `sim-01/value` 历史行（含临时驱动运行产生的正常模拟数据）；是否应清理成演示基线数据，需要用户决定。
7. **本地运行状态**：CI 阶段核对时 Docker Desktop 已运行、项目三容器运行中、`3307` 监听，`8080/8081/1883` 未见 Windows 监听；新会话是否需要重新启动完整链路验证，需要确认。
8. **无关 Docker 容器**：机器上同时有 `docker-nginx-1`、`docker-worker-1`、`docker-api-1` 等 dify 容器运行中，属于其他项目；不要触碰。
9. **交接文档维护节奏（讨论中）**：用户提出“是再进行多轮对话后我再让你生成迁移交接文档，还是每一次对话后都更新迁移交接文档呢”。当前尚未决定；此前实际做法是每个阶段完成并提交后，由用户明确要求“更新交接文档并提交推送”。待用户选定节奏后，记录为固定流程。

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
| Testcontainers 版本覆盖 `1.21.4`（两个 `pom.xml`） | `iot-platform/pom.xml`、`modbus-driver/pom.xml` 均有 `<testcontainers.version>1.21.4</testcontainers.version>`；新增 test 依赖 `spring-boot-testcontainers`、`junit-jupiter`（平台另有 `mysql`） | 一致 |
| 平台 `AbstractIntegrationTest`：`MySQLContainer`（`mysql:8.0`，`MountableFile` 复制 `db/schema.sql`、`db/02_device_task.sql` 到 `/docker-entrypoint-initdb.d/01_schema.sql`、`02_device_task.sql`）+ `GenericContainer` EMQX `emqx/emqx:6.3.3` + `@DynamicPropertySource` | 源码逐项核对一致；`<testResources>` 把 `${project.basedir}/../sql` 复制到 classpath `db/`，`target/test-classes/db/` 已确认含两个脚本 | 一致 |
| 驱动 `AbstractIntegrationTest`：EMQX `emqx/emqx:6.3.3` + JDK `HttpServer` 配置桩（127.0.0.1 随机端口，空配置 JSON，请求计数） | 源码一致；测试日志确认 `version=test-empty devices=0 tasks=0 skipped=0`，请求计数 ≥ 1 | 一致 |
| 两个 `application-test.yaml`、测试断言与 `IotPlatformApplicationTests`/`ModbusDriverApplicationTests` 各 2 个测试 | 源码与 Surefire 报告一致（平台 35、驱动 13）；测试日志确认随机端口（如 `2531`/`2608`/`2644`）、profile `test`、无 8080/401 | 一致 |
| 全量测试最新结果 | 2026-12-17 两轮全量 `mvn -B test` 均 `BUILD SUCCESS`，每轮 48/48（iot-platform 35、modbus-driver 13），0 失败/错误/跳过；Surefire 报告时间 2026-12-17 12:28:10~12:28:52 | 已实际执行验证 |
| `fe3f0f3` 仅新增 `.github/workflows/ci.yml`、修改 `README.md` | `git show --stat fe3f0f3`：2 files changed, 50 insertions(+), 2 deletions(-)，`create mode 100644 .github/workflows/ci.yml`；未涉及生产代码/pom/sql/compose | 一致 |
| `ci.yml` 触发/权限/并发/matrix/steps 与预览一致 | 源码逐项核对：`push`/`pull_request`（`branches: [main]`）、`workflow_dispatch`、`permissions: contents: read`、`concurrency` 取消、`ubuntu-latest`、`timeout-minutes: 20`、`fail-fast: false`、`module: [iot-platform, modbus-driver]`、Temurin 17、Maven 缓存 `**/pom.xml`、`mvn -B -ntp test`、失败上传 Surefire artifact；SnakeYAML 解析 `YAML_OK`，4 个 steps | 一致 |
| CI 同命令本地验证 | 2026-12-17 16:33 `mvn -B -ntp test`：iot-platform 35/35、modbus-driver 13/13，`BUILD SUCCESS`；日志 `/tmp/ci-platform.log`、`/tmp/ci-driver.log`；平台随机端口 MySQL `14193`、EMQX `14304`；驱动 `version=test-empty devices=0 tasks=0 skipped=0`；Ryuk 清理后仅剩项目容器与无关容器 | 已实际执行验证 |
| GitHub Actions 首轮运行 | 推送后通过 `gh run watch 50011812148` 观察：结论 `success`；`test (modbus-driver)` 36s、日志 `Tests run: 13`、`应用采集配置 version=test-empty`；`test (iot-platform)` 56s、日志 `Tests run: 35`、随机 JDBC 端口 `32769`；两 job 均 `BUILD SUCCESS` | 已验证通过 |

核对结论：**入库质量阶段实现与摘要高度一致；唯一明确事实性差异是测试数量（早期摘要 32 → targeted 实际 33，全量 46）；`pointKey` trim 的实现位置比摘要描述更具体（在 `DeviceDataConvert`）；E2E 原始日志已删除，只能依据停写前对话记录和最终环境状态复核。Testcontainers 阶段（`a003481`）的文件、版本覆盖、容器定义、配置桩与测试结果已按仓库源码、Surefire 报告与运行日志逐项核对一致。CI 阶段（`fe3f0f3`）的 workflow 内容、README 修改、YAML 解析与本地同命令 48/48 已验证一致；推送后 GitHub Actions 首轮 run `50011812148` 已实际观察通过（35+13）。本地提交与远端同步状态以 `git log` 与 `git status` 为准。**

### 12.2 不确定或丢失信息
- **上下文压缩次数**：我可见的是至少 1 次自动摘要注入；系统未暴露累计压缩次数及损失率/召回率，无法量化【不确定】。
- **早期对话原话**：除第 2 节引用的内容外，很多用户消息、助手分析与工具输出只剩摘要，无法逐字恢复【缺失】；入库质量“预览”的完整原文未逐字保留，只能确认用户以“按此实现”批准及摘要中的决策清单【不确定全文】。
- **E2E 原始日志/helper**：`/tmp/MqttPublish.java`、`/tmp/iot-quality-platform.log`、`/tmp/iot-quality-driver.log`、测试日志和 PID 文件已删除；E2E 细节来自停写前对话记录与摘要【缺失原始文件】。
- **历史 Docker/my-mysql 报错全文**：曾记录 Docker daemon 连接失败及容器退出，但原始错误字符串未完整保留【不确定】。
- **本地配置/凭据**：未读取本地 `.env` 与 `application.yaml` 内容，避免泄露；实际端口、密码和本地覆盖项可能与示例不同【不确定】；`docker-compose.yaml` 和示例配置中的值已核对。
- **MySQL 卷名**：README 写明命名卷 `iot-project_mysql-data`，本次未执行 `docker volume ls` 复核【不确定】。
- **驱动关闭历史实现细节**：用户曾要求 `collectThread.join(6000)`；当前代码实际为 `CollectorTaskScheduler` 使用 `ScheduledThreadPoolExecutor.awaitTermination(shutdownJoinTimeoutMs=6000)`，以及 `DeviceConnectionManager` 的 3 秒 `tryLock` 关闭逻辑；早期具体改动过程在摘要中未完整保留【不确定历史细节】。
- **全量测试状态（最新）**：2026-12-17 16:33 CI 阶段按 `mvn -B -ntp test` 验证 48/48（iot-platform 35、modbus-driver 13），Surefire 报告时间 2026-12-17 16:33:14~16:33:52；日志 `/tmp/ci-platform.log`、`/tmp/ci-driver.log`。此前 12:28 两轮 `mvn -B test` 同为 48/48，日志 `/tmp/tc-*.log`；更早 2026-12-16 的 46/46 日志已被后续运行取代【可能已被清理】。
- **GitHub Actions 首轮运行状态（已验证）**：run `50011812148` 已 `completed/success`，driver job 36s、platform job 56s。runner 上 Maven 版本由 `ubuntu-latest` 预装决定，未固定版本【不确定具体版本】；runner 上容器镜像首次拉取耗时已包含在 job 耗时内（未单独计时）。
- **Docker / 端口当前状态**：2026-12-17 CI 阶段核对 Docker Desktop 运行中（Server 29.8.0），项目容器 `my-mysql`、`my-emqx`、`my-modbus-sim` 运行中，另有无关 dify 容器；`3307` 监听，`8080/8081/1883` 未见 Windows 监听。此前一次核对曾发现 Docker Desktop 未运行。状态可能随本项目外进程变化，新会话需重新核对【核对时间 2026-12-17 16:33 前后】。
- **旧功能未在本轮重新验证**：控制接口、配置快照、驱动热更新等已在之前阶段验证/提交，本次只读检查源码与 README，未重新跑其完整 E2E【对话证据 + 代码事实，非本轮实测】。

## 13. 新会话开场建议（下一步先做什么）

1. **先读本交接文档 + 只读检查**：
   ```bash
   cd "/c/Users/29307/Desktop/iot-project"
   git status --short --branch
   git log -8 --oneline
   ```
   预期 `HEAD` 为本次交接文档补充提交，其下为 `f54bacd`（文档）、`fe3f0f3`（GitHub Actions CI）、`09a2153`（文档）、`a003481`（Testcontainers）、`726ea02`、`d282b79`、`02fc348`；`main...origin/main` 同步、工作区干净且无未跟踪文件。
2. 当前 CI（`fe3f0f3`）与交接文档更新均已提交推送，不需要重复提交。GitHub Actions 首轮已通过（run `50011812148`：`test (iot-platform)` 56s、`test (modbus-driver)` 36s）；后续 push/PR 会继续自动运行，如失败按 Actions 日志与 Surefire artifact 排查。
3. 下一阶段按讨论建议为接口安全模块（Spring Security + JWT + RBAC + 过滤器 + 审计接口），但必须等用户明确确认并预览方案后再动手；交接文档维护节奏待用户决定。
4. 测试现状与重跑方式：
   - Testcontainers 自包含测试需要 **Docker Desktop 运行**（CI 阶段验证时已启动）：
     ```bash
     cd "/c/Users/29307/Desktop/iot-project/iot-platform" && mvn -B -ntp test
     cd "/c/Users/29307/Desktop/iot-project/modbus-driver" && mvn -B -ntp test
     ```
   - 预期合计 48 个测试（平台 35、驱动 13）；不需要本地 MySQL/EMQX，也不依赖 8080；
   - 纯单元测试（不启动 Spring 上下文/Docker）可按需用 `-Dtest=...` 指定测试类；
   - Maven 退出后若看到随机命名 emqx/ryuk 容器，等待约 10 秒让 Ryuk 清理，不要手工删。
5. 若要本地启动完整链路（先征得用户同意并确认 Docker Desktop 已启动）：`docker compose up -d`，再按 README 启动平台/驱动；注意 8080 可能被无关项目占用，本地验证优先用 8081 等端口。
6. 保持所有约束：先预览再改、敏感文件不提交、禁止 `docker compose down -v` / 删除数据卷、不要操作无关容器、Windows 进程用真实 PID + `taskkill //F //PID`、Git Bash 不要直接 `curl -d` 中文 JSON、不宣称 GitHub Actions 已跑绿（需实际观察）、测试/验证后清理临时数据与临时进程。

---

## 精简版交接包（≤800字）

项目 `C:\Users\29307\Desktop\iot-project`。仓库 `https://github.com/changmenhaihu/IOT_lhy`，`main`。最近提交：`02fc348` 入库质量检查、`d282b79`/`726ea02`/`09a2153` 交接文档、`a003481` Testcontainers 测试基础设施、`fe3f0f3` 新增 GitHub Actions CI、`f54bacd` 交接文档，本次为 CI 阶段第二次文档补充提交（只改 `MIGRATION_HANDOFF_v1.md`，SHA 见 `git log -1`）；均已推送并同步 `origin/main`，工作区干净。

CI 阶段（`fe3f0f3`）：新增 `.github/workflows/ci.yml`，push/PR 到 `main` 与手动触发；`ubuntu-latest` + 矩阵 `[iot-platform, modbus-driver]`（`fail-fast: false`）；Temurin 17、Maven 缓存 `**/pom.xml`、`mvn -B -ntp test`；失败上传 surefire artifact；`contents: read`、并发取消、`timeout-minutes: 20`；README 加 CI 徽章并更新限制/路线图；未改生产代码/pom/sql/compose。

约束：改代码/改文档/提交前先预览并获确认（本次用户已授权“实验并验证后直接提交推送，同时更新交接文档”）；不提交 `.env`、本地 `application.yaml`/`application.yml`、`data/dead-letter/`、`iot-code.jpg`；不覆盖本地配置；不删 MySQL 卷、不 `docker compose down -v`；不动无关 dify 容器；Windows 停 Java 用真实 PID `taskkill //F //PID`；Git Bash 不用中文 `curl -d` JSON。

状态：2026-12-17 16:33 按 CI 同命令 `mvn -B -ntp test` 本地验证 48/48（平台 35、驱动 13，自包含、不依赖本地库/8080）；之前两轮 `mvn -B test` 也是 48/48；`ci.yml` 用 SnakeYAML 解析通过；推送后 GitHub Actions 首轮 run `50011812148` 已通过（`test (iot-platform)` 56s/35 测试、`test (modbus-driver)` 36s/13 测试，均 `BUILD SUCCESS`）。Docker Desktop 运行中，项目三容器在跑，`3307` 监听，8080/8081 空闲；本地 DB 保留 sim-01/value 与任务 1；业务集成测试尚未编写；交接文档维护节奏待用户决定。

下一步：只读 `git status/log`；等用户确认下一阶段（建议接口安全：Spring Security + JWT + RBAC + 过滤器 + 审计），先预览再实现。
