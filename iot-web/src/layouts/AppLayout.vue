<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { routes } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { useDashboardStore } from '@/stores/dashboard'
import { hasAnyPerm } from '@/utils/perm'
import type { ChangePasswordRequest } from '@/types/api'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const dashboard = useDashboardStore()

const menuGroups = computed(() => {
  const groups = new Map<string, { title: string; index: string; children: { index: string; title: string; icon: string }[] }>()
  const layoutRoute = routes.find((r) => r.path === '/')
  for (const child of layoutRoute?.children ?? []) {
    if (child.meta?.hidden || !child.meta?.title) continue
    const required = child.meta.perm ? [child.meta.perm] : (child.meta.perms ?? [])
    if (!hasAnyPerm(required)) continue
    const groupName = child.meta.group || '其他'
    if (!groups.has(groupName)) {
      groups.set(groupName, { title: groupName, index: groupName, children: [] })
    }
    groups.get(groupName)!.children.push({
      index: child.path,
      title: child.meta.title,
      icon: child.meta.icon || 'Menu',
    })
  }
  return Array.from(groups.values())
})

const activeMenu = computed(() => `/${route.path.replace(/^\//, '')}`)

const wsLabel = computed(() => {
  switch (dashboard.wsState) {
    case 'connected':
      return 'WS 已连接'
    case 'connecting':
      return 'WS 连接中'
    case 'reconnecting':
      return `WS 重连中 #${dashboard.wsRetryAttempt}`
    default:
      return 'WS 未连接'
  }
})

const wsTone = computed(() => {
  if (dashboard.wsState === 'connected') return 'ok'
  if (dashboard.wsState === 'connecting' || dashboard.wsState === 'reconnecting') return 'warn'
  return 'idle'
})

watch(
  () => auth.token,
  (token, previous) => {
    if (token && token !== previous) {
      dashboard.disconnectWs()
      dashboard.connectWs()
    } else if (!token) {
      dashboard.disconnectWs()
    }
  },
)

onMounted(() => {
  if (auth.token) dashboard.connectWs()
})

const pwdVisible = ref(false)
const pwdForm = ref<ChangePasswordRequest>({ oldPassword: '', newPassword: '', confirmPassword: '' })
const pwdSaving = ref(false)

async function handleLogout(): Promise<void> {
  dashboard.disconnectWs()
  await auth.logout()
  await router.push('/login')
}

async function submitPassword(): Promise<void> {
  pwdSaving.value = true
  try {
    await auth.changePassword(pwdForm.value)
    ElMessage.success('密码已修改，请重新登录')
    pwdVisible.value = false
    dashboard.disconnectWs()
    await auth.logout()
    await router.push('/login')
  } finally {
    pwdSaving.value = false
  }
}
</script>

<template>
  <el-container class="iot-layout">
    <el-aside width="220px" class="iot-aside">
      <div class="brand">
        <span class="brand-mark" />
        <span class="brand-text">IoT 工业管控平台</span>
      </div>
      <el-menu :default-active="activeMenu" router class="iot-menu">
        <el-menu-item v-if="hasAnyPerm(['device:view', 'data:view', 'command:query'])" index="/dashboard">
          <el-icon><Monitor /></el-icon>
          <span>实时看板</span>
        </el-menu-item>
        <el-sub-menu v-for="group in menuGroups" :key="group.index" :index="group.index">
          <template #title>{{ group.title }}</template>
          <el-menu-item
            v-for="item in group.children"
            :key="item.index"
            :index="`/${item.index}`"
          >
            <el-icon><component :is="item.icon" /></el-icon>
            <span>{{ item.title }}</span>
          </el-menu-item>
        </el-sub-menu>
      </el-menu>
      <div class="aside-footer">v0.1.0 · 工业控制台</div>
    </el-aside>

    <el-container class="iot-main">
      <el-header height="52px" class="iot-header">
        <div class="header-title">{{ route.meta.title || '控制台' }}</div>
        <div class="header-right">
          <div class="ws-indicator">
            <span class="status-dot" :class="`tone-${wsTone}`" />
            <span>{{ wsLabel }}</span>
          </div>
          <el-dropdown trigger="click">
            <span class="user-chip">
              <el-icon><User /></el-icon>
              {{ auth.nickname }}
              <el-icon><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item @click="pwdVisible = true">修改密码</el-dropdown-item>
                <el-dropdown-item divided @click="handleLogout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="iot-content">
        <router-view />
      </el-main>
    </el-container>

    <el-dialog v-model="pwdVisible" title="修改密码" width="420px">
      <el-form :model="pwdForm" label-width="88px">
        <el-form-item label="原密码">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="pwdForm.newPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="确认密码">
          <el-input v-model="pwdForm.confirmPassword" type="password" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdVisible = false">取消</el-button>
        <el-button type="primary" :loading="pwdSaving" @click="submitPassword">确认修改</el-button>
      </template>
    </el-dialog>
  </el-container>
</template>

<style scoped lang="scss">
.iot-layout {
  height: 100%;
}

.iot-aside {
  background: var(--iot-aside);
  border-right: 1px solid var(--iot-border);
  display: flex;
  flex-direction: column;
}

.brand {
  height: 52px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 16px;
  border-bottom: 1px solid var(--iot-border);
  font-size: 14px;
  font-weight: 500;
  letter-spacing: 0.5px;
}

.brand-mark {
  width: 8px;
  height: 20px;
  background: var(--iot-accent);
  border-radius: 2px;
}

.iot-menu {
  flex: 1;
  border-right: none;
  background: transparent;
  --el-menu-bg-color: transparent;
  --el-menu-text-color: var(--iot-muted);
  --el-menu-active-color: var(--iot-text);
  --el-menu-hover-bg-color: var(--iot-menu-hover);
  --el-menu-sub-item-height: 36px;
  --el-menu-item-height: 40px;
}

.aside-footer {
  padding: 10px 16px;
  color: var(--iot-muted);
  font-size: 11px;
  border-top: 1px solid var(--iot-border);
}

.iot-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 18px;
  background: var(--iot-panel);
  border-bottom: 1px solid var(--iot-border);
}

.header-title {
  font-size: 14px;
  font-weight: 500;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 20px;
}

.ws-indicator {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--iot-muted);
  font-size: 12px;
}

.user-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  color: var(--iot-text);
}

.iot-content {
  padding: 14px;
  overflow: auto;
}
</style>
