<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    status: string
    label?: string
    dot?: boolean
  }>(),
  { dot: true },
)

type Tone = 'ok' | 'warn' | 'danger' | 'idle'

// 工业风语义色：正常绿 / 告警黄橙 / 故障红 / 离线灰
const TONE_MAP: Record<string, Tone> = {
  ONLINE: 'ok',
  SUCCESS: 'ok',
  RESOLVED: 'ok',
  CONNECTED: 'ok',
  ENABLED: 'ok',
  PENDING: 'warn',
  SENT: 'warn',
  TIMEOUT: 'warn',
  RETRYING: 'warn',
  REPLAYING: 'warn',
  FAILED: 'danger',
  ERROR: 'danger',
  ABANDONED: 'danger',
  OFFLINE: 'idle',
  DISABLED: 'idle',
  CANCELLED: 'idle',
}

const tone = computed<Tone>(() => TONE_MAP[props.status.toUpperCase()] ?? 'idle')
const text = computed(() => props.label || props.status)
</script>

<template>
  <span class="status-tag" :class="`tone-${tone}`">
    <span v-if="dot" class="status-dot" />
    {{ text }}
  </span>
</template>
