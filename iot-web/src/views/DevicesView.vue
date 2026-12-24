<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { managementApi } from '@/api/management'
import { usePagedTable } from '@/composables/usePagedTable'
import { hasPerm } from '@/utils/perm'
import { formatTime, formatValue } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'
import type {
  CollectionTask,
  CollectionTaskRequest,
  Device,
  DeviceCreateRequest,
  DeviceData,
  DevicePoint,
  DevicePointCreateRequest,
  DevicePointUpdateRequest,
  DeviceUpdateRequest,
} from '@/types/management'

const can = {
  add: hasPerm('device:add'),
  update: hasPerm('device:update'),
  delete: hasPerm('device:delete'),
  pointView: hasPerm('point:view'),
  pointAdd: hasPerm('point:add'),
  pointUpdate: hasPerm('point:update'),
  pointDelete: hasPerm('point:delete'),
  taskView: hasPerm('task:view'),
  taskAdd: hasPerm('task:add'),
  taskUpdate: hasPerm('task:update'),
  taskDelete: hasPerm('task:delete'),
  dataView: hasPerm('data:view'),
  control: hasPerm('control:execute'),
}

const devices = usePagedTable((page, size) => managementApi.listDevices(page, size))
const activeDevice = ref<Device | null>(null)
const drawerVisible = ref(false)
const activeTab = ref('points')
const dataRows = ref<DeviceData[]>([])
const dataLoading = ref(false)

const points = usePagedTable((page, size) =>
  managementApi.listPoints(activeDevice.value!.deviceId, page, size),
)
const tasks = usePagedTable((page, size) =>
  managementApi.listTasks(activeDevice.value!.deviceId, page, size),
)
const history = usePagedTable((page, size) =>
  managementApi.listStatusHistory(activeDevice.value!.deviceId, page, size),
)

const deviceDialogVisible = ref(false)
const deviceEditingId = ref<string | null>(null)
const deviceSaving = ref(false)
const deviceForm = reactive<DeviceCreateRequest & DeviceUpdateRequest>({
  deviceId: '',
  deviceName: '',
  protocol: 'modbus-tcp',
  host: '',
  port: 502,
  slaveId: 1,
  enabled: true,
  description: '',
})

const pointDialogVisible = ref(false)
const editingPointKey = ref<string | null>(null)
const pointSaving = ref(false)
const pointForm = reactive<DevicePointCreateRequest>(blankPoint())

const taskDialogVisible = ref(false)
const editingTaskId = ref<number | null>(null)
const taskSaving = ref(false)
const taskForm = reactive<CollectionTaskRequest>(blankTask())

const controlDialogVisible = ref(false)
const controlPoint = ref<DevicePoint | null>(null)
const controlValue = ref<number>(0)
const controlSaving = ref(false)

const drawerTitle = computed(() =>
  activeDevice.value
    ? `${activeDevice.value.deviceName || activeDevice.value.deviceId} (${activeDevice.value.deviceId})`
    : '设备详情',
)

function blankPoint(): DevicePointCreateRequest {
  return {
    pointKey: '',
    pointName: '',
    registerAddress: 0,
    registerCount: 1,
    dataType: 'float32',
    byteOrder: 'ABCD',
    scaleFactor: 1,
    valueOffset: 0,
    unit: '',
    writable: false,
    enabled: true,
  }
}

function blankTask(): CollectionTaskRequest {
  return {
    taskName: '',
    startAddress: 0,
    registerCount: 10,
    pollIntervalMs: 1000,
    enabled: true,
    description: '',
  }
}

function openCreateDevice(): void {
  deviceEditingId.value = null
  Object.assign(deviceForm, {
    deviceId: '',
    deviceName: '',
    protocol: 'modbus-tcp',
    host: '',
    port: 502,
    slaveId: 1,
    enabled: true,
    description: '',
  })
  deviceDialogVisible.value = true
}

function openEditDevice(row: Device): void {
  deviceEditingId.value = row.deviceId
  Object.assign(deviceForm, {
    deviceId: row.deviceId,
    deviceName: row.deviceName ?? '',
    protocol: row.protocol ?? '',
    host: row.host ?? '',
    port: row.port ?? 502,
    slaveId: row.slaveId ?? 1,
    enabled: row.enabled ?? true,
    description: row.description ?? '',
  })
  deviceDialogVisible.value = true
}

async function submitDevice(): Promise<void> {
  deviceSaving.value = true
  try {
    if (deviceEditingId.value) {
      const { deviceId: _ignored, ...payload } = deviceForm
      await managementApi.updateDevice(deviceEditingId.value, payload as DeviceUpdateRequest)
      ElMessage.success('设备已更新')
    } else {
      await managementApi.createDevice(deviceForm as DeviceCreateRequest)
      ElMessage.success('设备已创建')
    }
    deviceDialogVisible.value = false
    await devices.load()
  } finally {
    deviceSaving.value = false
  }
}

async function removeDevice(row: Device): Promise<void> {
  try {
    const action = await ElMessageBox.confirm(
      `删除设备 ${row.deviceId}？如需同时删除其点位与采集任务，请选择「级联删除」。`,
      '删除设备',
      {
        confirmButtonText: '级联删除',
        cancelButtonText: '仅删除设备',
        closeOnClickModal: false,
        distinguishCancelAndClose: true,
        type: 'warning',
      },
    )
    if (action !== 'confirm' && action !== 'cancel') return
    await managementApi.deleteDevice(row.deviceId, action === 'confirm')
    ElMessage.success('设备已删除')
    await devices.load()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') return
  }
}

function openDrawer(row: Device, tab = 'points'): void {
  activeDevice.value = row
  activeTab.value = tab
  drawerVisible.value = true
  void loadActiveTab()
}

async function loadActiveTab(): Promise<void> {
  if (!activeDevice.value) return
  try {
    if (activeTab.value === 'points' && can.pointView) await points.load(true)
    if (activeTab.value === 'tasks' && can.taskView) await tasks.load(true)
    if (activeTab.value === 'history') await history.load(true)
    if (activeTab.value === 'data' && can.dataView) {
      dataLoading.value = true
      try {
        dataRows.value = await managementApi.getDeviceData(activeDevice.value.deviceId, { limit: 100 })
      } finally {
        dataLoading.value = false
      }
    }
  } catch {
    // 拦截器已提示具体错误
  }
}

function openCreatePoint(): void {
  editingPointKey.value = null
  Object.assign(pointForm, blankPoint())
  pointDialogVisible.value = true
}

function openEditPoint(row: DevicePoint): void {
  editingPointKey.value = row.pointKey
  Object.assign(pointForm, {
    pointKey: row.pointKey,
    pointName: row.pointName,
    registerAddress: row.registerAddress,
    registerCount: row.registerCount ?? 1,
    dataType: row.dataType ?? '',
    byteOrder: row.byteOrder ?? '',
    scaleFactor: row.scaleFactor == null ? null : Number(row.scaleFactor),
    valueOffset: row.valueOffset == null ? null : Number(row.valueOffset),
    unit: row.unit ?? '',
    writable: row.writable ?? false,
    enabled: row.enabled ?? true,
  })
  pointDialogVisible.value = true
}

async function submitPoint(): Promise<void> {
  if (!activeDevice.value) return
  pointSaving.value = true
  try {
    if (editingPointKey.value) {
      const { pointKey: _ignored, ...payload } = pointForm
      await managementApi.updatePoint(activeDevice.value.deviceId, editingPointKey.value, payload as DevicePointUpdateRequest)
      ElMessage.success('点位已更新')
    } else {
      await managementApi.createPoint(activeDevice.value.deviceId, pointForm)
      ElMessage.success('点位已创建')
    }
    pointDialogVisible.value = false
    await points.load()
  } finally {
    pointSaving.value = false
  }
}

async function removePoint(row: DevicePoint): Promise<void> {
  if (!activeDevice.value) return
  try {
    await ElMessageBox.confirm(`删除点位 ${row.pointKey}？`, '删除点位', { type: 'warning' })
    await managementApi.deletePoint(activeDevice.value.deviceId, row.pointKey)
    ElMessage.success('点位已删除')
    await points.load()
  } catch {
    // 用户取消
  }
}

function openControl(row: DevicePoint): void {
  controlPoint.value = row
  controlValue.value = 0
  controlDialogVisible.value = true
}

async function submitControl(): Promise<void> {
  if (!activeDevice.value || !controlPoint.value) return
  controlSaving.value = true
  try {
    const res = await managementApi.sendCommand(activeDevice.value.deviceId, controlPoint.value.pointKey, {
      value: controlValue.value,
    })
    ElMessage.success(`控制指令已受理：${res.commandId}（${res.status}）`)
    controlDialogVisible.value = false
  } finally {
    controlSaving.value = false
  }
}

function openCreateTask(): void {
  editingTaskId.value = null
  Object.assign(taskForm, blankTask())
  taskDialogVisible.value = true
}

function openEditTask(row: CollectionTask): void {
  editingTaskId.value = row.id
  Object.assign(taskForm, {
    taskName: row.taskName,
    startAddress: row.startAddress,
    registerCount: row.registerCount,
    pollIntervalMs: row.pollIntervalMs ?? 1000,
    enabled: row.enabled ?? true,
    description: row.description ?? '',
  })
  taskDialogVisible.value = true
}

async function submitTask(): Promise<void> {
  if (!activeDevice.value) return
  taskSaving.value = true
  try {
    if (editingTaskId.value) {
      await managementApi.updateTask(activeDevice.value.deviceId, editingTaskId.value, taskForm)
      ElMessage.success('采集任务已更新')
    } else {
      await managementApi.createTask(activeDevice.value.deviceId, taskForm)
      ElMessage.success('采集任务已创建')
    }
    taskDialogVisible.value = false
    await tasks.load()
  } finally {
    taskSaving.value = false
  }
}

async function removeTask(row: CollectionTask): Promise<void> {
  if (!activeDevice.value) return
  try {
    await ElMessageBox.confirm(`删除采集任务 ${row.taskName}？`, '删除任务', { type: 'warning' })
    await managementApi.deleteTask(activeDevice.value.deviceId, row.id)
    ElMessage.success('采集任务已删除')
    await tasks.load()
  } catch {
    // 用户取消
  }
}
</script>

<template>
  <div class="page-wrap">
    <div class="toolbar iot-panel">
      <div class="toolbar-title">设备管理</div>
      <div class="toolbar-right">
        <el-button v-if="can.add" type="primary" size="small" @click="openCreateDevice">新增设备</el-button>
        <el-button size="small" :loading="devices.loading.value" @click="devices.load()">刷新</el-button>
      </div>
    </div>

    <div class="iot-panel table-panel">
      <el-table :data="devices.records.value" v-loading="devices.loading.value" size="small">
        <el-table-column prop="deviceId" label="设备 ID" min-width="120" show-overflow-tooltip />
        <el-table-column prop="deviceName" label="名称" min-width="130" show-overflow-tooltip />
        <el-table-column label="协议 / 地址" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono">{{ row.protocol || '—' }} · {{ row.host || '—' }}:{{ row.port ?? '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="从站" width="68">
          <template #default="{ row }"><span class="mono">{{ row.slaveId ?? '—' }}</span></template>
        </el-table-column>
        <el-table-column label="在线" width="80">
          <template #default="{ row }">
            <StatusTag :status="row.online ? 'ONLINE' : 'OFFLINE'" :label="row.online ? '在线' : '离线'" />
          </template>
        </el-table-column>
        <el-table-column label="可达" width="80">
          <template #default="{ row }">
            <StatusTag :status="row.reachable ? 'CONNECTED' : 'DISABLED'" :label="row.reachable ? '可达' : '不可达'" />
          </template>
        </el-table-column>
        <el-table-column label="启用" width="70">
          <template #default="{ row }">{{ row.enabled ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column label="最近心跳" width="150">
          <template #default="{ row }"><span class="mono muted">{{ formatTime(row.lastHeartbeatAt) }}</span></template>
        </el-table-column>
        <el-table-column label="离线原因" min-width="140" show-overflow-tooltip>
          <template #default="{ row }"><span class="muted">{{ row.offlineReason || '—' }}</span></template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDrawer(row, 'points')">详情</el-button>
            <el-button v-if="can.update" link type="primary" size="small" @click="openEditDevice(row)">编辑</el-button>
            <el-button v-if="can.delete" link type="danger" size="small" @click="removeDevice(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="devices.page.value"
          v-model:page-size="devices.size.value"
          :total="devices.total.value"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="devices.load(true)"
          @current-change="devices.load()"
        />
      </div>
    </div>

    <el-dialog v-model="deviceDialogVisible" :title="deviceEditingId ? '编辑设备' : '新增设备'" width="520px">
      <el-form :model="deviceForm" label-width="90px">
        <el-form-item label="设备 ID" required>
          <el-input v-model="deviceForm.deviceId" :disabled="Boolean(deviceEditingId)" placeholder="字母/数字/下划线/短横线" />
        </el-form-item>
        <el-form-item label="设备名称" required><el-input v-model="deviceForm.deviceName" /></el-form-item>
        <el-form-item label="协议"><el-input v-model="deviceForm.protocol" /></el-form-item>
        <el-form-item label="主机" required><el-input v-model="deviceForm.host" /></el-form-item>
        <el-form-item label="端口"><el-input-number v-model="deviceForm.port" :min="1" :max="65535" /></el-form-item>
        <el-form-item label="从站 ID"><el-input-number v-model="deviceForm.slaveId" :min="0" :max="255" /></el-form-item>
        <el-form-item label="启用"><el-switch v-model="deviceForm.enabled" /></el-form-item>
        <el-form-item label="描述"><el-input v-model="deviceForm.description" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="deviceDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="deviceSaving" @click="submitDevice">保存</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="drawerVisible" :title="drawerTitle" size="72%">
      <el-tabs v-model="activeTab" @tab-change="loadActiveTab">
        <el-tab-pane label="点位" name="points">
          <div v-if="can.pointAdd" class="tab-toolbar">
            <el-button type="primary" size="small" @click="openCreatePoint">新增点位</el-button>
          </div>
          <el-table :data="points.records.value" v-loading="points.loading.value" size="small">
            <el-table-column prop="pointKey" label="点位 Key" min-width="110" show-overflow-tooltip />
            <el-table-column prop="pointName" label="名称" min-width="120" show-overflow-tooltip />
            <el-table-column prop="registerAddress" label="寄存器地址" width="100" />
            <el-table-column prop="registerCount" label="寄存器数" width="84" />
            <el-table-column prop="dataType" label="类型" width="95" />
            <el-table-column prop="unit" label="单位" width="70" />
            <el-table-column label="可写" width="60"><template #default="{ row }">{{ row.writable ? '是' : '否' }}</template></el-table-column>
            <el-table-column label="启用" width="60"><template #default="{ row }">{{ row.enabled ? '是' : '否' }}</template></el-table-column>
            <el-table-column label="操作" width="180" fixed="right">
              <template #default="{ row }">
                <el-button v-if="can.control && row.writable" link type="primary" size="small" @click="openControl(row)">下发控制</el-button>
                <el-button v-if="can.pointUpdate" link type="primary" size="small" @click="openEditPoint(row)">编辑</el-button>
                <el-button v-if="can.pointDelete" link type="danger" size="small" @click="removePoint(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-bar">
            <el-pagination
              v-model:current-page="points.page.value"
              v-model:page-size="points.size.value"
              :total="points.total.value"
              layout="total, sizes, prev, pager, next"
              @size-change="points.load(true)"
              @current-change="points.load()"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="采集任务" name="tasks">
          <div v-if="can.taskAdd" class="tab-toolbar">
            <el-button type="primary" size="small" @click="openCreateTask">新增任务</el-button>
          </div>
          <el-table :data="tasks.records.value" v-loading="tasks.loading.value" size="small">
            <el-table-column prop="taskName" label="任务名称" min-width="140" show-overflow-tooltip />
            <el-table-column prop="startAddress" label="起始地址" width="90" />
            <el-table-column prop="registerCount" label="寄存器数" width="90" />
            <el-table-column prop="pollIntervalMs" label="轮询间隔(ms)" width="110" />
            <el-table-column label="启用" width="70"><template #default="{ row }">{{ row.enabled ? '是' : '否' }}</template></el-table-column>
            <el-table-column prop="description" label="描述" min-width="140" show-overflow-tooltip />
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <el-button v-if="can.taskUpdate" link type="primary" size="small" @click="openEditTask(row)">编辑</el-button>
                <el-button v-if="can.taskDelete" link type="danger" size="small" @click="removeTask(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-bar">
            <el-pagination
              v-model:current-page="tasks.page.value"
              v-model:page-size="tasks.size.value"
              :total="tasks.total.value"
              layout="total, sizes, prev, pager, next"
              @size-change="tasks.load(true)"
              @current-change="tasks.load()"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="状态历史" name="history">
          <el-table :data="history.records.value" v-loading="history.loading.value" size="small">
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <StatusTag :status="row.online ? 'ONLINE' : 'OFFLINE'" :label="row.online ? '在线' : '离线'" />
              </template>
            </el-table-column>
            <el-table-column label="可达" width="80"><template #default="{ row }">{{ row.reachable ? '是' : '否' }}</template></el-table-column>
            <el-table-column prop="collectorId" label="采集器" min-width="120" show-overflow-tooltip />
            <el-table-column prop="offlineReason" label="离线原因" min-width="160" show-overflow-tooltip />
            <el-table-column label="变更时间" width="160"><template #default="{ row }"><span class="mono muted">{{ formatTime(row.changedAt) }}</span></template></el-table-column>
          </el-table>
          <div class="pagination-bar">
            <el-pagination
              v-model:current-page="history.page.value"
              v-model:page-size="history.size.value"
              :total="history.total.value"
              layout="total, sizes, prev, pager, next"
              @size-change="history.load(true)"
              @current-change="history.load()"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="最近数据" name="data">
          <el-table :data="dataRows" v-loading="dataLoading" size="small" max-height="480">
            <el-table-column prop="pointKey" label="点位" min-width="120" />
            <el-table-column label="数值" width="110"><template #default="{ row }"><span class="mono">{{ formatValue(row.metricValue, 4) }}</span></template></el-table-column>
            <el-table-column label="事件时间" width="160"><template #default="{ row }"><span class="mono muted">{{ formatTime(row.eventTime) }}</span></template></el-table-column>
            <el-table-column label="接收时间" width="160"><template #default="{ row }"><span class="mono muted">{{ formatTime(row.receivedAt) }}</span></template></el-table-column>
          </el-table>
          <div v-if="!dataLoading && dataRows.length === 0" class="empty-hint">暂无历史数据</div>
        </el-tab-pane>
      </el-tabs>
    </el-drawer>

    <el-dialog v-model="pointDialogVisible" :title="editingPointKey ? '编辑点位' : '新增点位'" width="520px">
      <el-form :model="pointForm" label-width="100px">
        <el-form-item label="点位 Key" required>
          <el-input v-model="pointForm.pointKey" :disabled="Boolean(editingPointKey)" />
        </el-form-item>
        <el-form-item label="点位名称" required><el-input v-model="pointForm.pointName" /></el-form-item>
        <el-form-item label="寄存器地址" required><el-input-number v-model="pointForm.registerAddress" :min="0" :max="65535" /></el-form-item>
        <el-form-item label="寄存器数"><el-input-number v-model="pointForm.registerCount" :min="1" :max="2" /></el-form-item>
        <el-form-item label="数据类型"><el-input v-model="pointForm.dataType" /></el-form-item>
        <el-form-item label="字节序"><el-input v-model="pointForm.byteOrder" /></el-form-item>
        <el-form-item label="倍率"><el-input-number v-model="pointForm.scaleFactor" :precision="4" :step="0.1" /></el-form-item>
        <el-form-item label="偏移"><el-input-number v-model="pointForm.valueOffset" :precision="4" :step="0.1" /></el-form-item>
        <el-form-item label="单位"><el-input v-model="pointForm.unit" /></el-form-item>
        <el-form-item label="可写 / 启用">
          <el-switch v-model="pointForm.writable" />
          <el-switch v-model="pointForm.enabled" class="ml-12" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pointDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="pointSaving" @click="submitPoint">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="taskDialogVisible" :title="editingTaskId ? '编辑采集任务' : '新增采集任务'" width="480px">
      <el-form :model="taskForm" label-width="100px">
        <el-form-item label="任务名称" required><el-input v-model="taskForm.taskName" /></el-form-item>
        <el-form-item label="起始地址" required><el-input-number v-model="taskForm.startAddress" :min="0" :max="65535" /></el-form-item>
        <el-form-item label="寄存器数" required><el-input-number v-model="taskForm.registerCount" :min="1" :max="125" /></el-form-item>
        <el-form-item label="轮询间隔(ms)"><el-input-number v-model="taskForm.pollIntervalMs" :min="100" :step="100" /></el-form-item>
        <el-form-item label="启用"><el-switch v-model="taskForm.enabled" /></el-form-item>
        <el-form-item label="描述"><el-input v-model="taskForm.description" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="taskDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="taskSaving" @click="submitTask">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="controlDialogVisible" title="下发控制指令" width="380px">
      <p class="control-target mono">{{ activeDevice?.deviceId }} / {{ controlPoint?.pointKey }}</p>
      <el-form label-width="80px">
        <el-form-item label="目标值" required>
          <el-input-number v-model="controlValue" :precision="4" :step="1" controls-position="right" class="w-full" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="controlDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="controlSaving" @click="submitControl">下发（202 受理）</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
@use '@/styles/page' as *;
</style>
