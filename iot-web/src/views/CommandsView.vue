<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { commandsApi } from '@/api/commands'
import { usePagedTable } from '@/composables/usePagedTable'
import { hasPerm } from '@/utils/perm'
import { formatTime, formatValue } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'
import type { CommandStatusResponse } from '@/types/dashboard'

const canExecute = hasPerm('control:execute')
const filters = reactive({ deviceId: '', status: '' })
const detailVisible = ref(false)
const detail = ref<CommandStatusResponse | null>(null)

const commandStatuses = ['SENT', 'SUCCESS', 'FAILED', 'TIMEOUT', 'CANCELLED']

const commands = usePagedTable((page, size) =>
  commandsApi.list({
    page,
    size,
    deviceId: filters.deviceId.trim() || undefined,
    status: filters.status || undefined,
  }),
)

function reload(): void {
  void commands.load(true)
}

function openDetail(row: CommandStatusResponse): void {
  detail.value = row
  detailVisible.value = true
}

async function cancel(row: CommandStatusResponse): Promise<void> {
  try {
    await ElMessageBox.confirm(`取消指令 ${row.commandId}？`, '取消指令', { type: 'warning' })
    await commandsApi.cancel(row.commandId)
    ElMessage.success('指令已取消')
    await commands.load()
  } catch {
    // 用户取消或 409 冲突（拦截器已提示）
  }
}

async function retry(row: CommandStatusResponse): Promise<void> {
  try {
    await ElMessageBox.confirm(`按原参数新建一条指令重试 ${row.commandId}？`, '人工重试', { type: 'warning' })
    const res = await commandsApi.retry(row.commandId)
    ElMessage.success(`已创建新指令：${res.commandId}（${res.status}）`)
    await commands.load()
  } catch {
    // 用户取消或 409 冲突（拦截器已提示）
  }
}
</script>

<template>
  <div class="page-wrap">
    <div class="toolbar iot-panel">
      <div class="toolbar-left">
        <span class="toolbar-title">指令中心</span>
        <el-input v-model="filters.deviceId" size="small" clearable placeholder="按设备 ID 筛选" class="toolbar-input" @keyup.enter="reload" />
        <el-select v-model="filters.status" size="small" clearable placeholder="全部状态" class="toolbar-input" @change="reload">
          <el-option v-for="s in commandStatuses" :key="s" :label="s" :value="s" />
        </el-select>
        <el-button size="small" @click="reload">查询</el-button>
      </div>
      <div class="toolbar-right">
        <span class="muted">仅 SENT 可取消；FAILED / TIMEOUT / CANCELLED 可人工重试</span>
        <el-button size="small" :loading="commands.loading.value" @click="commands.load()">刷新</el-button>
      </div>
    </div>

    <div class="iot-panel table-panel">
      <el-table :data="commands.records.value" v-loading="commands.loading.value" size="small">
        <el-table-column prop="commandId" label="指令 ID" min-width="160" show-overflow-tooltip />
        <el-table-column prop="deviceId" label="设备 ID" min-width="110" show-overflow-tooltip />
        <el-table-column prop="pointKey" label="点位" min-width="100" show-overflow-tooltip />
        <el-table-column label="目标值" width="90"><template #default="{ row }"><span class="mono">{{ formatValue(row.value, 4) }}</span></template></el-table-column>
        <el-table-column label="状态" width="100"><template #default="{ row }"><StatusTag :status="row.status" /></template></el-table-column>
        <el-table-column label="重试" width="78"><template #default="{ row }"><span class="mono">{{ row.attempt }}/{{ row.maxAttempts }}</span></template></el-table-column>
        <el-table-column label="迟到 ACK" width="86"><template #default="{ row }">{{ row.lateAck ? '是' : '否' }}</template></el-table-column>
        <el-table-column label="错误" min-width="150" show-overflow-tooltip>
          <template #default="{ row }"><span class="muted">{{ row.errorMessage || row.errorCode || '—' }}</span></template>
        </el-table-column>
        <el-table-column label="创建时间" width="150"><template #default="{ row }"><span class="mono muted">{{ formatTime(row.createdAt) }}</span></template></el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
            <el-button v-if="canExecute && row.status === 'SENT'" link type="warning" size="small" @click="cancel(row)">取消</el-button>
            <el-button v-if="canExecute && ['FAILED', 'TIMEOUT', 'CANCELLED'].includes(row.status)" link type="primary" size="small" @click="retry(row)">重试</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="commands.page.value"
          v-model:page-size="commands.size.value"
          :total="commands.total.value"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="commands.load(true)"
          @current-change="commands.load()"
        />
      </div>
    </div>

    <el-dialog v-model="detailVisible" title="指令详情" width="520px">
      <el-descriptions v-if="detail" :column="2" border size="small">
        <el-descriptions-item label="指令 ID" :span="2"><span class="mono">{{ detail.commandId }}</span></el-descriptions-item>
        <el-descriptions-item label="设备 ID">{{ detail.deviceId }}</el-descriptions-item>
        <el-descriptions-item label="点位">{{ detail.pointKey }}</el-descriptions-item>
        <el-descriptions-item label="目标值">{{ formatValue(detail.value, 4) }}</el-descriptions-item>
        <el-descriptions-item label="状态"><StatusTag :status="detail.status" /></el-descriptions-item>
        <el-descriptions-item label="尝试次数">{{ detail.attempt }} / {{ detail.maxAttempts }}</el-descriptions-item>
        <el-descriptions-item label="迟到 ACK">{{ detail.lateAck ? '是' : '否' }}</el-descriptions-item>
        <el-descriptions-item label="错误码">{{ detail.errorCode || '—' }}</el-descriptions-item>
        <el-descriptions-item label="错误信息" :span="2">{{ detail.errorMessage || '—' }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ formatTime(detail.createdAt) }}</el-descriptions-item>
        <el-descriptions-item label="最近下发">{{ formatTime(detail.lastSentAt) }}</el-descriptions-item>
        <el-descriptions-item label="ACK 时间">{{ formatTime(detail.ackedAt) }}</el-descriptions-item>
        <el-descriptions-item label="超时时间">{{ formatTime(detail.timeoutAt) }}</el-descriptions-item>
      </el-descriptions>
      <p class="muted detail-note">后端仅提供 attempt / maxAttempts 当前值，无逐次尝试历史明细。</p>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
@use '@/styles/page' as *;

.detail-note {
  margin: 12px 0 0;
  font-size: 11px;
}
</style>
