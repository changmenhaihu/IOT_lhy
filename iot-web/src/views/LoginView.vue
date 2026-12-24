<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import type { LoginRequest } from '@/types/api'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const formRef = ref<FormInstance>()
const form = ref<LoginRequest>({ username: '', password: '' })
const loading = ref(false)

const rules: FormRules<LoginRequest> = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

async function submit(): Promise<void> {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    await auth.login(form.value)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
    await router.replace(redirect)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <section class="login-intro">
      <div class="intro-mark" />
      <h1>IoT 工业物联网管控平台</h1>
      <p class="intro-sub">设备接入 · 实时采集 · 指令控制 · 死信治理</p>
      <div class="intro-metrics">
        <div><span class="mono">Modbus TCP</span><small>采集协议</small></div>
        <div><span class="mono">MQTT / EMQX</span><small>消息总线</small></div>
        <div><span class="mono">WebSocket</span><small>实时看板</small></div>
      </div>
    </section>

    <section class="login-box">
      <div class="iot-panel login-card">
        <div class="login-title">账号登录</div>
        <div class="login-desc">请使用平台分配的管理账号登录</div>
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
          <el-form-item label="账号" prop="username">
            <el-input v-model="form.username" placeholder="请输入账号" autocomplete="username" size="large" />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              show-password
              placeholder="请输入密码"
              autocomplete="current-password"
              size="large"
              @keyup.enter="submit"
            />
          </el-form-item>
          <el-button type="primary" size="large" class="login-btn" :loading="loading" @click="submit">
            登录
          </el-button>
        </el-form>
        <div class="dev-hint">开发种子账号：<span class="mono">admin / admin123</span>（仅用于本地开发）</div>
      </div>
    </section>
  </div>
</template>

<style scoped lang="scss">
.login-page {
  height: 100%;
  display: grid;
  grid-template-columns: 1.2fr 1fr;
  background: var(--iot-bg);
}

.login-intro {
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 0 12%;
  border-right: 1px solid var(--iot-border);
  background: #0e1928;

  h1 {
    margin: 20px 0 8px;
    font-size: 28px;
    font-weight: 500;
    letter-spacing: 1px;
  }
}

.intro-mark {
  width: 36px;
  height: 6px;
  background: var(--iot-accent);
}

.intro-sub {
  margin: 0;
  color: var(--iot-muted);
  font-size: 14px;
}

.intro-metrics {
  display: flex;
  gap: 28px;
  margin-top: 48px;
  div {
    display: flex;
    flex-direction: column;
    gap: 4px;
    padding-left: 12px;
    border-left: 2px solid var(--iot-border);
    span {
      font-size: 14px;
      color: var(--iot-text);
    }
    small {
      color: var(--iot-muted);
      font-size: 11px;
    }
  }
}

.login-box {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.login-card {
  width: 100%;
  max-width: 360px;
  padding: 28px;
}

.login-title {
  font-size: 20px;
  font-weight: 500;
}

.login-desc {
  margin: 6px 0 22px;
  color: var(--iot-muted);
  font-size: 12px;
}

.login-btn {
  width: 100%;
}

.dev-hint {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--iot-border);
  color: var(--iot-muted);
  font-size: 11px;
}
</style>
