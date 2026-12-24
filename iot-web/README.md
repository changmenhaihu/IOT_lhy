# iot-web — 工业物联网管理后台与实时看板

基于 Vite + Vue 3 + TypeScript 的纯前端工程，对接 `iot-platform` Spring Boot 后端，不嵌入任何后端工程。当前已完成**阶段 2（实时看板 REST 快照 + ECharts + WebSocket 指数退避重连）**与**阶段 3/4（设备管理、指令中心、死信管理、审计日志、用户与角色权限）**，全部占位页已替换为真实页面。

## 本地启动

```bash
cd iot-web
cp .env.example .env.local   # 可选，默认走 Vite 代理
npm install
npm run dev                  # http://localhost:5173
npm run build                # vue-tsc --noEmit && vite build
```

后端需先启动在 `http://localhost:8080`。Vite 开发代理配置（见 `vite.config.ts`）：

| 前缀 | 目标 | 说明 |
|---|---|---|
| `/api` | `http://localhost:8080` | REST 接口，避免本地 CORS |
| `/ws` | `ws://localhost:8080`（`ws: true`） | WebSocket 握手与消息，同源代理 |

生产部署时把 `.env.example` 中的变量改为真实地址：`VITE_API_BASE_URL`、`VITE_WS_URL`。注意后端 `iot.websocket.allowed-origins` 默认为空（仅同源），跨域部署需在后端显式配置前端域名白名单。

## 默认开发账号

`admin / admin123`（仅开发种子账号，登录页提示，不硬编码进业务逻辑）。`operator` 为只读/受限操作员账号，权限以服务端 `GET /api/auth/me` 返回的 `permList` 为准；前端仅做菜单与按钮显隐，**服务端 `@RequirePerm` 才是最终鉴权**。

## 权限说明

后端共 32 项权限：`admin` 全量；`operator` 拥有 `device:view, point:view, task:view, data:view, control:execute, command:query`；`deadletter:view` / `deadletter:replay` 仅 admin。前端提供 `v-perm="'deadletter:replay'"` 指令与 `hasPerm()` 函数，无权限时隐藏元素。

## 接口契约

- 成功响应由后端包裹为 `{ code: 0, message: "ok", data, timestamp }`，Axios 拦截器自动解包 `data`。
- 例外：`GET /api/collector/config` 返回未包裹的 `CollectorConfigResponse`，拦截器已按路径跳过解包。
- 错误响应 `{ timestamp, code, status, error, message, path }`；拦截器统一提示 `400/401/403/404/409/503`，`401` 清除 token 并跳转登录（后端无 429）。
- 分页参数 `page`（从 1 起）、`size`（≤100），返回 `{ records, total, page, size }`。

## WebSocket 说明（阶段 2 已接入）

- 端点：`/ws/dashboard`（由 `VITE_WS_URL` 配置，前端自动补全当前 host 与 `ws/wss` 协议）。
- 鉴权：握手 query token `?token=<token>`，或连接后 5 秒内发送首帧 `{"type":"auth","token":"<token>"}`；关闭码 `4001` 认证失败、`4002` 认证超时、`4003` 登录失效。
- 订阅：默认全量；`{"type":"subscribe","deviceIds":["sim-01"]}` 按设备过滤，空数组重置全量；`types` 可按主题过滤；`unsubscribe` / `ping` 同格式。前端切换设备时先发 `unsubscribe {deviceIds: []}` 重置，再发 `subscribe` 指定设备，避免多次切换累积。
- 下行信封 `{ type, timestamp, payload }`：控制类 `welcome / subscribed / unsubscribed / pong / error`；业务类 `data`（实时数据批量）、`device_status`、`command_status`。主题按既有权限裁剪，不新增权限种子。
- 客户端策略（`src/ws/dashboardClient.ts`）：指数退避 `1s → 30s` 上限并叠加 20% 抖动；每 25s 发 `ping`，超过 40s 未收到 `pong` 主动断开触发重连；`4001` / `4003` 及 `AUTH_FAILED` / `TOKEN_EXPIRED` 错误帧为终态，清 token 并跳转登录，不无意义重连；`4002` 认证超时允许退避重试。
- 后端当前**不提供**定时概览统计与死信告警 WS 事件，看板概览通过 REST 组合获取。

## 阶段 2 看板口径（不改后端）

1. `GET /api/dashboard/overview` 不存在 → 首屏用 `GET /api/devices`（按 size=100 翻页拉全量，最多 20 页）、`GET /api/commands`、`GET /api/dead-letters?status=PENDING` 组合；各模块按权限独立加载，单个接口失败不影响其他模块。
2. 「今日入库量 / 指令成功率」无统计接口 → 固定显示「—」并标注「不估算」，不伪造数据。
3. 设备列表仅 `page/size`，无服务端关键字搜索；点位/任务按 `deviceId` 分页。
4. 指令无 attempt 历史明细接口，仅展示 `attempt/maxAttempts` 当前值。
5. 实时趋势 ECharts 数据源 = 选中设备 `GET /api/devices/{deviceId}/data?limit=100` 历史点 + WS `data` 增量，按 `deviceId|pointKey|timestamp` 去重，最多保留 300 点；无数据时明确提示，不生成模拟曲线。

## 阶段 3/4 页面口径（不改后端）

| 路由 | 页面 | 关键能力 |
|---|---|---|
| `/devices` | 设备管理 | 设备分页 CRUD、级联/非级联删除（删除弹窗双按钮）、详情抽屉含点位/采集任务/状态历史/最近数据；可写点位支持下发控制（202 受理） |
| `/commands` | 指令中心 | 按 `deviceId` / `status` 分页筛选、详情、取消（仅 `SENT`）、人工重试（仅 `FAILED/TIMEOUT/CANCELLED`，新建指令） |
| `/dead-letters` | 死信管理 | 按 `deviceId` / `errorType` / `status` 分页筛选、单条重放/放弃、按筛选批量重放（≤50）并展示汇总 |
| `/audit/logs` | 审计日志 | 按 `userId` / `module` / `isSuccess` 分页筛选，展开查看请求参数与响应结果 |
| `/system/users` | 用户管理 | 用户分页 CRUD、分配角色（全量覆盖，预选当前 `roleIds`） |
| `/system/roles` | 角色权限 | 角色 CRUD、权限项 CRUD、分配权限（全量覆盖） |

## 已识别的后端契约差异（待确认，不改后端）

1. 设备列表仅 `page/size`，无服务端关键字搜索；点位/任务按 `deviceId` 分页。
2. 指令无 attempt 历史明细接口，仅 `attempt/maxAttempts` 当前值。
3. 后端无按角色查询已分配权限的接口，角色权限分配为全量覆盖：弹窗中已显式警示需勾选该角色应拥有的全部权限。
4. `GET /api/collector/config` 快照接口暂未在前端页面展示，拦截器已保留免解包处理。

## 目录结构

```text
src/
├── api/         # 后端接口封装（auth、dashboard、management、commands、deadletters、system）
├── ws/          # 原生 WebSocket 客户端（指数退避重连、心跳、过滤）
├── stores/      # Pinia 状态（auth、dashboard）
├── composables/ # usePagedTable 统一分页表格状态
├── router/      # 路由表与权限守卫
├── views/       # 页面（看板 + 6 个管理页 + 登录/403）
├── layouts/     # 工业风控制台布局
├── components/  # 通用组件（StatusTag 状态灯/标签）
├── types/       # 契约类型（api、dashboard、management、system）
├── styles/      # SCSS 主题变量、工业风样式与页面共用样式
└── utils/       # Axios 拦截器、权限函数与指令、格式化
```
