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

const TONE_MAP: Record<string, Tone> = {
  ONLINE: 'ok',
  SUCCESS: 'ok',
  RESOLVED: 'ok',
  CONNECTED: 'ok',
  PENDING: 'warn',
  SENT: 'warn',
  TIMEOUT: 'warn',
  RETRYING: 'warn',
  OFFLINE: 'danger',
  FAILED: 'danger',
  ABANDONED: 'danger',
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
