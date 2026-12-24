import { ref } from 'vue'
import type { PageResult } from '@/types/api'

/**
 * 统一分页表格状态：page 从 1 起，size ≤ 100，与后端 PageRequest 一致。
 * loader 直接读取组件内的筛选 ref，切换筛选时调用 load(true) 重置页码。
 */
export function usePagedTable<T>(
  loader: (page: number, size: number) => Promise<PageResult<T>>,
  defaultSize = 20,
) {
  const records = ref<T[]>([]) as { value: T[] }
  const total = ref(0)
  const page = ref(1)
  const size = ref(defaultSize)
  const loading = ref(false)

  async function load(resetPage = false): Promise<void> {
    if (resetPage) page.value = 1
    loading.value = true
    try {
      const result = await loader(page.value, size.value)
      records.value = result.records
      total.value = result.total
    } finally {
      loading.value = false
    }
  }

  return { records, total, page, size, loading, load }
}
