<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const title = computed(() => (route.meta.title as string | undefined) || '功能页面')
const perm = computed(() => (route.meta.perm as string | undefined) || (route.meta.perms as string[] | undefined)?.join(' / '))
</script>

<template>
  <div class="iot-panel placeholder">
    <div class="iot-panel-title">{{ title }}</div>
    <div class="placeholder-body">
      <strong>页面规划中</strong>
      <p>功能将在后续阶段实现，依赖后端权限：<span class="mono">{{ perm || '已登录' }}</span></p>
    </div>
  </div>
</template>

<style scoped lang="scss">
.placeholder-body {
  padding: 60px 20px;
  text-align: center;
  color: var(--iot-muted);
  p {
    margin-top: 10px;
  }
}
</style>
