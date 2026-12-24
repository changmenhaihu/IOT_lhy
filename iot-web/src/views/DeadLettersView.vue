<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { deadLettersApi } from '@/api/deadletters'
import { usePagedTable } from '@/composables/usePagedTable'
import { hasPerm } from '@/utils/perm'
import { formatTime, formatValue } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'
import type { DeadLetterBatchReplayResponse } from '@/types/management'
import type { DeadLetterResponse } from '@/types/dashboard'

const canReplay = hasPerm('deadletter:replay')
const filters = reactive({ deviceId: '', errorType: '', status: '' })
const batchResult = ref<DeadLetterBatchReplayResponse | null>(null)
const batchLoading = ref(false)

const statuses = ['PENDING', 'RESOLVED', 'ABANDONED']

const deadLetters = usePagedTable((page, size) =>
  deadLettersApi.list({
    page,
    size,
    deviceId: filters.deviceId.trim() || undefined,
    errorType: filters.errorType.trim() || undefined,
    status: filters.status || undefined,
  }),
)

function reload(): void {
  void deadLetters.load(true)
}

async function replay(row: DeadLetterResponse): Promise<void> {
  try {
    const res = await deadLettersApi.replay(row.id)
    if (res.success) {
      ElMessage.success(`死信 #${row.id} 重放成功并入库`)
    } else {
      ElMessage.warning(`死信 #${row.id} 重放失败（${res.status}，累计 ${res.replayCount} 次）：${res.error || '未知原因'}`)
    }
    await deadLetters.load()
  } catch {
    // 409 冲突等由拦截器提示
  }
}

async function abandon(row: DeadLetterResponse): Promise<void> {
  try {
    const { value } = await ElMessageBox.prompt('填写放弃原因（留空则记为「人工放弃」）', `放弃死信 #${row.id}`, {
      confirmButtonText: '确认放弃',
      inputPlaceholder: '例如：数据源已修复无需重放',
    })
    await deadLettersApi.abandon(row.id, value?.trim() || undefined)
    ElMessage.success(`死信 #${row.id} 已放弃`)
    await deadLetters.load()
  } catch {
    // 用户取消或 409 冲突
  }
}

async function batchReplay(): Promise<void> {
  batchLoading.value = true
  try {
    batchResult.value = await deadLettersApi.replayBatch({
      deviceId: filters.deviceId.trim() || undefined,
      errorType: filters.errorType.trim() || undefined,
      limit: 50,
    })
    ElMessage.success(
      `批量重放完成：请求 ${batchResult.value.requested}，成功 ${batchResult.value.succeeded}，失败 ${batchResult.value.failed}，熔断 ${batchResult.value.abandoned}，跳过 ${batchResult.value.skipped}`,
    )
    await deadLetters.load()
  } finally {
    batchLoading.value = false
  }
}
</script>

<template>
  <div class="page-wrap">
    <div class="toolbar iot-panel">
      <div class="toolbar-left">
        <span class="toolbar-title">死信管理</span>
        <el-input v-model="filters.deviceId" size="small" clearable placeholder="设备 ID" class="toolbar-input" @keyup.enter="reload" />
        <el-input v-model="filters.errorType" size="small" clearable placeholder="错误类型" class="toolbar-input" @keyup.enter="reload" />
        <el-select v-model="filters.status" size="small" clearable placeholder="全部状态" class="toolbar-input" @change="reload">
          <el-option v-for="s in statuses" :key="s" :label="s" :value="s" />
        </el-select>
        <el-button size="small" @click="reload">查询</el-button>
      </div>
      <div class="toolbar-right">
        <el-button v-if="canReplay" type="warning" size="small" :loading="batchLoading" @click="batchReplay">按筛选批量重放（≤50）</el-button>
        <el-button size="small" :loading="deadLetters.loading.value" @click="deadLetters.load()">刷新</el-button>
      </div>
    </div>

    <div v-if="batchResult" class="iot-panel batch-summary">
      <span>最近批量重放：</span>
      <span>参与 <b class="mono">{{ batchResult.requested }}</b></span>
      <span class="tone-ok-text">成功 <b class="mono">{{ batchResult.succeeded }}</b></span>
      <span class="tone-warn-text">失败 <b class="mono">{{ batchResult.failed }}</b></span>
      <span class="tone-danger-text">熔断 <b class="mono">{{ batchResult.abandoned }}</b></span>
      <span class="muted">跳过 <b class="mono">{{ batchResult.skipped }}</b></span>
    </div>

    <div class="iot-panel table-panel">
      <el-table :data="deadLetters.records.value" v-loading="deadLetters.loading.value" size="small">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="deviceId" label="设备 ID" min-width="110" show-overflow-tooltip />
        <el-table-column prop="pointKey" label="点位" min-width="100" show-overflow-tooltip />
        <el-table-column label="数值" width="90"><template #default="{ row }"><span class="mono">{{ formatValue(row.metricValue, 4) }}</span></template></el-table-column>
        <el-table-column label="事件时间" width="150"><template #default="{ row }"><span class="mono muted">{{ formatTime(row.eventTime) }}</span></template></el-table-column>
        <el-table-column prop="errorType" label="错误类型" min-width="120" show-overflow-tooltip />
        <el-table-column prop="error" label="错误详情" min-width="160" show-overflow-tooltip />
        <el-table-column label="状态" width="105"><template #default="{ row }"><StatusTag :status="row.status" /></template></el-table-column>
        <el-table-column label="尝试 / 重放" width="105"><template #default="{ row }"><span class="mono">{{ row.attempts }} / {{ row.replayCount }}</span></template></el-table-column>
        <el-table-column label="最近重放错误" min-width="160" show-overflow-tooltip>
          <template #default="{ row }"><span class="muted">{{ row.lastError || '—' }}</span></template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canReplay && row.replayable" link type="primary" size="small" @click="replay(row)">重放</el-button>
            <el-button v-if="canReplay && row.status === 'PENDING'" link type="danger" size="small" @click="abandon(row)">放弃</el-button>
            <span v-if="!canReplay" class="muted">只读</span>
          </template>
        </el-table-column>
      </el-table>
      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="deadLetters.page.value"
          v-model:page-size="deadLetters.size.value"
          :total="deadLetters.total.value"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="deadLetters.load(true)"
          @current-change="deadLetters.load()"
        />
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
@use '@/styles/page' as *;

.batch-summary {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  padding: 8px 14px;
  font-size: 12px;
}

.tone-ok-text { color: var(--iot-ok); }
.tone-warn-text { color: var(--iot-warn); }
.tone-danger-text { color: var(--iot-danger); }
</style>
