<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { ElMessage } from 'element-plus'
import { useDashboardStore } from '@/stores/dashboard'
import { hasPerm } from '@/utils/perm'
import { formatClock, formatTime, formatValue } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'
import type { Device } from '@/types/dashboard'

echarts.use([LineChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer])

const store = useDashboardStore()
const chartEl = ref<HTMLDivElement | null>(null)
let chart: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null
let chartTimer: ReturnType<typeof setTimeout> | null = null
let chartDirty = false
const CHART_REFRESH_INTERVAL_MS = 800

const canViewDevice = hasPerm('device:view')
const canViewData = hasPerm('data:view')
const canViewCommand = hasPerm('command:query')
const canViewDeadLetter = hasPerm('deadletter:view')

const wsLabel = computed(() => {
  switch (store.wsState) {
    case 'connected':
      return '实时推送已连接'
    case 'connecting':
      return '正在建立实时连接'
    case 'reconnecting':
      return `连接中断，第 ${store.wsRetryAttempt} 次重连中`
    default:
      return '实时推送未连接（仅 REST 快照）'
  }
})

const wsTone = computed(() => {
  if (store.wsState === 'connected') return 'ok'
  if (store.wsState === 'connecting' || store.wsState === 'reconnecting') return 'warn'
  return 'idle'
})

const seriesList = computed(() => {
  const grouped = new Map<string, [number, number][]>()
  for (const p of store.trendPoints) {
    const key = store.selectedDeviceId ? p.pointKey : `${p.deviceId} / ${p.pointKey}`
    const list = grouped.get(key) ?? []
    list.push([p.timestamp, p.value])
    grouped.set(key, list)
  }
  return Array.from(grouped.entries()).map(([name, data]) => ({ name, data }))
})

function cssVar(name: string, fallback: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim() || fallback
}

function renderChart(): void {
  if (!chart) return
  const muted = cssVar('--iot-muted', '#8fa3ba')
  const border = cssVar('--iot-border', '#26384f')
  const elevated = cssVar('--iot-elevated', '#18273b')
  const text = cssVar('--iot-text', '#e6edf5')
  chart.setOption(
    {
      backgroundColor: 'transparent',
      animation: false,
      grid: { left: 52, right: 18, top: 36, bottom: 34 },
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'cross' },
        backgroundColor: elevated,
        borderColor: border,
        textStyle: { color: text, fontSize: 12 },
      },
      legend: {
        type: 'scroll',
        top: 4,
        textStyle: { color: muted, fontSize: 11 },
        pageTextStyle: { color: muted },
      },
      xAxis: {
        type: 'time',
        axisLine: { lineStyle: { color: border } },
        axisLabel: { color: muted, fontSize: 11, formatter: (v: number) => formatClock(v) },
        splitLine: { show: false },
      },
      yAxis: {
        type: 'value',
        scale: true,
        axisLine: { show: false },
        axisLabel: { color: muted, fontSize: 11 },
        splitLine: { lineStyle: { color: border } },
      },
      color: [
        cssVar('--iot-accent', '#3b82f6'),
        cssVar('--iot-ok', '#22c55e'),
        cssVar('--iot-warn', '#f59e0b'),
        cssVar('--iot-danger', '#ef4444'),
        cssVar('--iot-idle', '#64748b'),
        '#06b6d4',
      ],
      series: seriesList.value.map((s) => ({
        name: s.name,
        type: 'line',
        showSymbol: false,
        smooth: false,
        lineStyle: { width: 1.6 },
        data: s.data,
      })),
    },
    true,
  )
}

function scheduleChartRender(): void {
  chartDirty = true
  if (chartTimer) return
  chartTimer = setTimeout(() => {
    chartTimer = null
    if (!chartDirty) return
    chartDirty = false
    renderChart()
  }, CHART_REFRESH_INTERVAL_MS)
}

async function refresh(): Promise<void> {
  try {
    await store.loadSnapshot()
  } catch {
    ElMessage.error('看板快照刷新失败，请稍后重试')
  }
}

async function onDeviceChange(deviceId: string): Promise<void> {
  try {
    await store.selectDevice(deviceId)
  } catch {
    ElMessage.error('切换设备失败，请稍后重试')
  }
}

function onRowClick(row: Device): void {
  const next = store.selectedDeviceId === row.deviceId ? '' : row.deviceId
  void onDeviceChange(next)
}

onMounted(() => {
  store.connectWs()
  if (chartEl.value) {
    chart = echarts.init(chartEl.value)
    resizeObserver = new ResizeObserver(() => chart?.resize())
    resizeObserver.observe(chartEl.value)
    renderChart()
  }
  void refresh()
})

watch(() => store.trendPoints, scheduleChartRender, { flush: 'post' })

onBeforeUnmount(() => {
  if (chartTimer) {
    clearTimeout(chartTimer)
    chartTimer = null
  }
  chartDirty = false
  resizeObserver?.disconnect()
  resizeObserver = null
  chart?.dispose()
  chart = null
})
</script>

<template>
  <div class="dashboard">
    <div class="toolbar iot-panel">
      <div class="toolbar-left">
        <span class="toolbar-title">运行态势</span>
        <span class="ws-chip" :class="`tone-${wsTone}`">
          <span class="status-dot" />
          {{ wsLabel }}
        </span>
        <span v-if="store.allowedTopics.length" class="toolbar-hint mono">
          订阅：{{ store.allowedTopics.join(', ') }}
        </span>
      </div>
      <div class="toolbar-right">
        <el-select
          v-if="canViewDevice || canViewData"
          :model-value="store.selectedDeviceId"
          placeholder="全部设备"
          size="small"
          clearable
          class="device-select"
          @update:model-value="onDeviceChange($event || '')"
        >
          <el-option label="全部设备" value="" />
          <el-option
            v-for="device in store.devices"
            :key="device.deviceId"
            :label="device.deviceName ? `${device.deviceName} (${device.deviceId})` : device.deviceId"
            :value="device.deviceId"
          />
        </el-select>
        <span class="toolbar-hint">刷新于 {{ formatClock(store.lastRefreshedAt) }}</span>
        <el-button size="small" :loading="store.loading" @click="refresh">刷新快照</el-button>
      </div>
    </div>

    <div class="kpi-row">
      <div v-if="canViewDevice" class="iot-panel kpi-card">
        <div class="kpi-label">在线设备数</div>
        <div class="kpi-value mono kpi-ok">{{ store.onlineCount }}</div>
        <div class="kpi-note">设备列表 online=true · 共 {{ store.totalDeviceCount }} 台</div>
      </div>
      <div v-if="canViewDevice" class="iot-panel kpi-card">
        <div class="kpi-label">离线设备数</div>
        <div class="kpi-value mono kpi-idle">{{ store.offlineCount }}</div>
        <div class="kpi-note">设备列表 online=false</div>
      </div>
      <div class="iot-panel kpi-card">
        <div class="kpi-label">今日入库量</div>
        <div class="kpi-value mono kpi-idle">—</div>
        <div class="kpi-note">后端无统计接口，不估算</div>
      </div>
      <div class="iot-panel kpi-card">
        <div class="kpi-label">指令成功率</div>
        <div class="kpi-value mono kpi-idle">—</div>
        <div class="kpi-note">后端无统计接口，不估算</div>
      </div>
      <div v-if="canViewDeadLetter" class="iot-panel kpi-card">
        <div class="kpi-label">死信 PENDING</div>
        <div class="kpi-value mono kpi-warn">{{ store.deadLetterPending ?? '—' }}</div>
        <div class="kpi-note">GET /api/dead-letters?status=PENDING</div>
      </div>
    </div>

    <div class="main-grid">
      <div v-if="canViewData" class="iot-panel chart-panel">
        <div class="iot-panel-title">
          <span>实时数据趋势</span>
          <span class="panel-sub">
            {{ store.selectedDeviceId ? `设备 ${store.selectedDeviceId}` : '全部设备' }} ·
            {{ store.trendPoints.length }} 点（REST 历史 + WS 增量）
          </span>
        </div>
        <div ref="chartEl" class="chart-body" />
        <div v-if="seriesList.length === 0" class="chart-empty">
          暂无数据点：选择设备后将加载最近 100 条历史数据，并随 WS 实时追加
        </div>
      </div>

      <div v-if="canViewDevice" class="iot-panel table-panel">
        <div class="iot-panel-title">
          <span>设备状态</span>
          <span class="panel-sub">点击行按设备过滤</span>
        </div>
        <el-table :data="store.devices" size="small" height="286" @row-click="onRowClick">
          <el-table-column prop="deviceId" label="设备 ID" min-width="110" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="mono link-cell">{{ row.deviceId }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="76">
            <template #default="{ row }">
              <StatusTag :status="row.online ? 'ONLINE' : 'OFFLINE'" :label="row.online ? '在线' : '离线'" />
            </template>
          </el-table-column>
          <el-table-column label="最近心跳 / 离线原因" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="muted-cell">{{ row.online ? formatTime(row.lastHeartbeatAt, false) : (row.offlineReason || '—') }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <div v-if="canViewCommand" class="iot-panel table-panel command-panel">
      <div class="iot-panel-title">
        <span>控制指令（最近 {{ store.commands.length }} 条）</span>
        <span class="panel-sub">WS command_status 实时刷新 · 无 attempt 历史明细</span>
      </div>
      <el-table :data="store.commands" size="small" height="200">
        <el-table-column prop="commandId" label="指令 ID" min-width="150" show-overflow-tooltip />
        <el-table-column prop="deviceId" label="设备" min-width="110" show-overflow-tooltip />
        <el-table-column prop="pointKey" label="点位" min-width="100" show-overflow-tooltip />
        <el-table-column prop="value" label="目标值" width="90">
          <template #default="{ row }">
            <span class="mono">{{ formatValue(row.value) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <StatusTag :status="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="重试" width="78">
          <template #default="{ row }">
            <span class="mono">{{ row.attempt }}/{{ row.maxAttempts }}</span>
          </template>
        </el-table-column>
        <el-table-column label="错误信息" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="muted-cell">{{ row.errorMessage || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="150">
          <template #default="{ row }">
            <span class="mono muted-cell">{{ formatTime(row.createdAt, false) }}</span>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<style scoped lang="scss">
.dashboard {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 9px 14px;
  flex-wrap: wrap;
}

.toolbar-left,
.toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.toolbar-title {
  font-weight: 500;
}

.toolbar-hint {
  color: var(--iot-muted);
  font-size: 11px;
}

.device-select {
  width: 240px;
}

.ws-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 8px;
  border: 1px solid currentColor;
  border-radius: 3px;
  font-size: 11px;
}

.kpi-row {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 12px;
}

.kpi-card {
  padding: 12px 14px;
}

.kpi-label {
  color: var(--iot-muted);
  font-size: 12px;
}

.kpi-value {
  margin: 8px 0 4px;
  font-size: 28px;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
}

.kpi-ok {
  color: var(--iot-ok);
}
.kpi-danger {
  color: var(--iot-danger);
}
.kpi-warn {
  color: var(--iot-warn);
}
.kpi-idle {
  color: var(--iot-muted);
}

.kpi-note {
  color: var(--iot-muted);
  font-size: 11px;
}

.main-grid {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(0, 1fr);
  gap: 12px;
}

.panel-sub {
  color: var(--iot-muted);
  font-size: 11px;
  font-weight: 400;
}

.chart-body {
  height: 260px;
  padding: 6px 10px 0;
}

.chart-empty {
  padding: 0 14px 12px;
  color: var(--iot-muted);
  font-size: 11px;
}

.link-cell {
  color: var(--iot-accent);
  cursor: pointer;
}

.muted-cell {
  color: var(--iot-muted);
}

.command-panel {
  min-height: 238px;
}

@media (max-width: 1200px) {
  .kpi-row {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 960px) {
  .kpi-row {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .main-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .device-select {
    width: 180px;
  }
}
</style>
