/**
 * 后端 LocalDateTime 为无时区 ISO 字符串（如 2026-12-24T16:44:44），
 * 按浏览器本地时间展示；空值统一显示「—」，不伪造数据。
 */
export function formatTime(iso?: string | null, withDate = true): string {
  if (!iso) return '—'
  const normalized = iso.replace(' ', 'T')
  const timestamp = Date.parse(normalized)
  if (Number.isNaN(timestamp)) return '—'
  const d = new Date(timestamp)
  const pad = (n: number) => String(n).padStart(2, '0')
  const hm = `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
  return withDate ? `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${hm}` : hm
}

export function shortTime(iso?: string | null): string {
  return formatTime(iso, false)
}

export function formatValue(value: number | string | null | undefined, digits = 2): string {
  if (value === null || value === undefined || value === '') return '—'
  const num = typeof value === 'number' ? value : Number(value)
  if (!Number.isFinite(num)) return String(value)
  return String(Number(num.toFixed(digits)))
}

export function formatClock(timestamp: number | null): string {
  if (!timestamp) return '—'
  const d = new Date(timestamp)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}
