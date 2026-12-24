<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { systemApi } from '@/api/system'
import { usePagedTable } from '@/composables/usePagedTable'
import { hasPerm } from '@/utils/perm'
import { formatTime } from '@/utils/format'
import type { SysRole, UserCreateRequest, UserResponse, UserUpdateRequest } from '@/types/system'

const can = {
  add: hasPerm('user:add'),
  update: hasPerm('user:update'),
  delete: hasPerm('user:delete'),
  assignRole: hasPerm('user:assignRole'),
}

const users = usePagedTable((page, size) => systemApi.listUsers(page, size))
const roles = ref<SysRole[]>([])

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const form = reactive<UserCreateRequest & UserUpdateRequest>({
  username: '',
  password: '',
  nickname: '',
  email: '',
  status: 1,
})

const roleDialogVisible = ref(false)
const roleTarget = ref<UserResponse | null>(null)
const selectedRoleIds = ref<number[]>([])
const roleSaving = ref(false)

function openCreate(): void {
  editingId.value = null
  Object.assign(form, { username: '', password: '', nickname: '', email: '', status: 1 })
  dialogVisible.value = true
}

function openEdit(row: UserResponse): void {
  editingId.value = row.id
  Object.assign(form, {
    username: row.username,
    password: '',
    nickname: row.nickname ?? '',
    email: row.email ?? '',
    status: row.status ?? 1,
  })
  dialogVisible.value = true
}

async function submit(): Promise<void> {
  saving.value = true
  try {
    if (editingId.value) {
      await systemApi.updateUser(editingId.value, {
        nickname: form.nickname || null,
        email: form.email || null,
        status: form.status ?? 1,
      })
      ElMessage.success('用户已更新')
    } else {
      await systemApi.createUser({
        username: form.username,
        password: form.password,
        nickname: form.nickname || null,
        email: form.email || null,
      })
      ElMessage.success('用户已创建')
    }
    dialogVisible.value = false
    await users.load()
  } finally {
    saving.value = false
  }
}

async function remove(row: UserResponse): Promise<void> {
  try {
    await ElMessageBox.confirm(`删除用户 ${row.username}？`, '删除用户', { type: 'warning' })
    await systemApi.deleteUser(row.id)
    ElMessage.success('用户已删除')
    await users.load()
  } catch {
    // 用户取消或 409 冲突
  }
}

async function openAssignRoles(row: UserResponse): Promise<void> {
  roleTarget.value = row
  selectedRoleIds.value = [...(row.roleIds ?? [])]
  roleDialogVisible.value = true
  try {
    roles.value = (await systemApi.listRoles(1, 100)).records
  } catch {
    roles.value = []
  }
}

async function submitRoles(): Promise<void> {
  if (!roleTarget.value) return
  roleSaving.value = true
  try {
    await systemApi.assignRoles(roleTarget.value.id, selectedRoleIds.value)
    ElMessage.success('角色已分配（需用户重新登录以刷新权限）')
    roleDialogVisible.value = false
    await users.load()
  } finally {
    roleSaving.value = false
  }
}
</script>

<template>
  <div class="page-wrap">
    <div class="toolbar iot-panel">
      <div class="toolbar-left"><span class="toolbar-title">用户管理</span></div>
      <div class="toolbar-right">
        <el-button v-if="can.add" type="primary" size="small" @click="openCreate">新增用户</el-button>
        <el-button size="small" :loading="users.loading.value" @click="users.load()">刷新</el-button>
      </div>
    </div>

    <div class="iot-panel table-panel">
      <el-table :data="users.records.value" v-loading="users.loading.value" size="small">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="username" label="用户名" min-width="120" />
        <el-table-column prop="nickname" label="昵称" min-width="120" show-overflow-tooltip />
        <el-table-column prop="email" label="邮箱" min-width="160" show-overflow-tooltip />
        <el-table-column label="状态" width="85">
          <template #default="{ row }">
            <StatusTag :status="row.status === 1 ? 'CONNECTED' : 'DISABLED'" :label="row.status === 1 ? '启用' : '禁用'" />
          </template>
        </el-table-column>
        <el-table-column label="角色数" width="80"><template #default="{ row }"><span class="mono">{{ row.roleIds?.length ?? 0 }}</span></template></el-table-column>
        <el-table-column label="创建时间" width="155"><template #default="{ row }"><span class="mono muted">{{ formatTime(row.createdAt) }}</span></template></el-table-column>
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <el-button v-if="can.assignRole" link type="primary" size="small" @click="openAssignRoles(row)">分配角色</el-button>
            <el-button v-if="can.update" link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="can.delete" link type="danger" size="small" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="users.page.value"
          v-model:page-size="users.size.value"
          :total="users.total.value"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="users.load(true)"
          @current-change="users.load()"
        />
      </div>
    </div>

    <el-dialog v-model="dialogVisible" :title="editingId ? '编辑用户' : '新增用户'" width="440px">
      <el-form :model="form" label-width="85px">
        <el-form-item label="用户名" required>
          <el-input v-model="form.username" :disabled="Boolean(editingId)" placeholder="字母/数字/下划线/点/短横线" />
        </el-form-item>
        <el-form-item v-if="!editingId" label="密码" required>
          <el-input v-model="form.password" type="password" show-password placeholder="6-64 位" />
        </el-form-item>
        <el-form-item label="昵称"><el-input v-model="form.nickname" /></el-form-item>
        <el-form-item label="邮箱"><el-input v-model="form.email" /></el-form-item>
        <el-form-item v-if="editingId" label="状态"><el-switch v-model="form.status" :active-value="1" :inactive-value="0" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="roleDialogVisible" :title="`分配角色 · ${roleTarget?.username || ''}`" width="420px">
      <el-checkbox-group v-model="selectedRoleIds" class="role-options">
        <el-checkbox v-for="role in roles" :key="role.id" :value="role.id">
          {{ role.roleName }} <span class="mono muted">({{ role.roleKey }})</span>
        </el-checkbox>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="roleDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="roleSaving" @click="submitRoles">保存分配</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
@use '@/styles/page' as *;

.role-options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
</style>
