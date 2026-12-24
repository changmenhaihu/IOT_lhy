<script setup lang="ts">
import { reactive } from 'vue'
import { systemApi } from '@/api/system'
import { usePagedTable } from '@/composables/usePagedTable'
import { formatTime } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'

const filters = reactive<{ userId: number | null; module: string; isSuccess: number | null }>({
  userId: null,
  module: '',
  isSuccess: null,
})

const modules = ['DEVICE', 'POINT', 'TASK', 'CONTROL', 'DEAD_LETTER', 'USER', 'ROLE', 'PERMISSION']

const logs = usePagedTable((page, size) =>
  systemApi.listAuditLogs({
    page,
    size,
    userId: filters.userId ?? undefined,
    module: filters.module || undefined,
    isSuccess: filters.isSuccess ?? undefined,
  }),
)

function reload(): void {
  void logs.load(true)
}
</script>

<template>
  <div class="page-wrap">
    <div class="toolbar iot-panel">
      <div class="toolbar-left">
        <span class="toolbar-title">审计日志</span>
        <el-input-number v-model="filters.userId" size="small" :min="1" controls-position="right" placeholder="用户 ID" class="toolbar-input" />
        <el-select v-model="filters.module" size="small" clearable placeholder="全部模块" class="toolbar-input" @change="reload">
          <el-option v-for="m in modules" :key="m" :label="m" :value="m" />
        </el-select>
        <el-select v-model="filters.isSuccess" size="small" clearable placeholder="全部结果" class="toolbar-input" @change="reload">
          <el-option label="成功" :value="1" />
          <el-option label="失败" :value="0" />
        </el-select>
        <el-button size="small" @click="reload">查询</el-button>
      </div>
      <div class="toolbar-right">
        <el-button size="small" :loading="logs.loading.value" @click="logs.load()">刷新</el-button>
      </div>
    </div>

    <div class="iot-panel table-panel">
      <el-table :data="logs.records.value" v-loading="logs.loading.value" size="small">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="payload-grid">
              <div><span class="muted">请求参数：</span><pre class="mono">{{ row.requestParams || '—' }}</pre></div>
              <div><span class="muted">响应结果：</span><pre class="mono">{{ row.responseResult || '—' }}</pre></div>
              <div v-if="row.errorMsg"><span class="muted">错误：</span><span>{{ row.errorMsg }}</span></div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column label="结果" width="86">
          <template #default="{ row }">
            <StatusTag :status="row.isSuccess === 1 ? 'SUCCESS' : 'FAILED'" :label="row.isSuccess === 1 ? '成功' : '失败'" />
          </template>
        </el-table-column>
        <el-table-column prop="module" label="模块" width="110" />
        <el-table-column prop="action" label="操作" min-width="130" show-overflow-tooltip />
        <el-table-column label="用户" width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.userName || '—' }} <span v-if="row.userId" class="mono muted">#{{ row.userId }}</span></template>
        </el-table-column>
        <el-table-column label="请求" min-width="180" show-overflow-tooltip>
          <template #default="{ row }"><span class="mono">{{ row.requestMethod }} {{ row.requestUrl }}</span></template>
        </el-table-column>
        <el-table-column prop="ip" label="IP" width="120" />
        <el-table-column label="耗时(ms)" width="90"><template #default="{ row }"><span class="mono">{{ row.costTime ?? '—' }}</span></template></el-table-column>
        <el-table-column label="创建时间" width="155"><template #default="{ row }"><span class="mono muted">{{ formatTime(row.createTime) }}</span></template></el-table-column>
      </el-table>
      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="logs.page.value"
          v-model:page-size="logs.size.value"
          :total="logs.total.value"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="logs.load(true)"
          @current-change="logs.load()"
        />
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
@use '@/styles/page' as *;

.payload-grid {
  display: grid;
  gap: 8px;
  padding: 8px 16px;
  font-size: 12px;

  pre {
    margin: 4px 0 0;
    white-space: pre-wrap;
    word-break: break-all;
    font-size: 11px;
    color: var(--iot-text);
  }
}
</style>
