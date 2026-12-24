<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { systemApi } from '@/api/system'
import { usePagedTable } from '@/composables/usePagedTable'
import { hasPerm } from '@/utils/perm'
import { formatTime } from '@/utils/format'
import type { PermissionRequest, RoleRequest, SysPermission, SysRole } from '@/types/system'

const can = {
  roleAdd: hasPerm('role:add'),
  roleUpdate: hasPerm('role:update'),
  roleDelete: hasPerm('role:delete'),
  assignPerm: hasPerm('role:assignPerm'),
  permView: hasPerm('perm:view'),
  permAdd: hasPerm('perm:add'),
  permUpdate: hasPerm('perm:update'),
  permDelete: hasPerm('perm:delete'),
}

const activeTab = ref('roles')
const roles = usePagedTable((page, size) => systemApi.listRoles(page, size))
const permissions = usePagedTable((page, size) => systemApi.listPermissions(page, size))
const allPermissions = ref<SysPermission[]>([])

const roleDialogVisible = ref(false)
const editingRoleId = ref<number | null>(null)
const roleSaving = ref(false)
const roleForm = reactive<RoleRequest>({ roleName: '', roleKey: '' })

const permDialogVisible = ref(false)
const permTarget = ref<SysRole | null>(null)
const selectedPermIds = ref<number[]>([])
const permAssignSaving = ref(false)

const itemDialogVisible = ref(false)
const editingPermId = ref<number | null>(null)
const itemSaving = ref(false)
const itemForm = reactive<PermissionRequest>({ permKey: '', permName: '', status: 1 })

function openCreateRole(): void {
  editingRoleId.value = null
  Object.assign(roleForm, { roleName: '', roleKey: '' })
  roleDialogVisible.value = true
}

function openEditRole(row: SysRole): void {
  editingRoleId.value = row.id
  Object.assign(roleForm, { roleName: row.roleName, roleKey: row.roleKey })
  roleDialogVisible.value = true
}

async function submitRole(): Promise<void> {
  roleSaving.value = true
  try {
    if (editingRoleId.value) {
      await systemApi.updateRole(editingRoleId.value, roleForm)
      ElMessage.success('角色已更新')
    } else {
      await systemApi.createRole(roleForm)
      ElMessage.success('角色已创建')
    }
    roleDialogVisible.value = false
    await roles.load()
  } finally {
    roleSaving.value = false
  }
}

async function removeRole(row: SysRole): Promise<void> {
  try {
    await ElMessageBox.confirm(`删除角色 ${row.roleName}？`, '删除角色', { type: 'warning' })
    await systemApi.deleteRole(row.id)
    ElMessage.success('角色已删除')
    await roles.load()
  } catch {
    // 用户取消或 409 冲突
  }
}

async function openAssignPermissions(row: SysRole): Promise<void> {
  permTarget.value = row
  permDialogVisible.value = true
  selectedPermIds.value = []
  try {
    allPermissions.value = (await systemApi.listPermissions(1, 100)).records
  } catch {
    allPermissions.value = []
  }
}

async function submitPermissions(): Promise<void> {
  if (!permTarget.value) return
  permAssignSaving.value = true
  try {
    await systemApi.assignPermissions(permTarget.value.id, selectedPermIds.value)
    ElMessage.success('角色权限已分配（相关用户需重新登录生效）')
    permDialogVisible.value = false
  } finally {
    permAssignSaving.value = false
  }
}

function openCreatePermission(): void {
  editingPermId.value = null
  Object.assign(itemForm, { permKey: '', permName: '', status: 1 })
  itemDialogVisible.value = true
}

function openEditPermission(row: SysPermission): void {
  editingPermId.value = row.id
  Object.assign(itemForm, { permKey: row.permKey, permName: row.permName, status: row.status ?? 1 })
  itemDialogVisible.value = true
}

async function submitPermission(): Promise<void> {
  itemSaving.value = true
  try {
    if (editingPermId.value) {
      await systemApi.updatePermission(editingPermId.value, itemForm)
      ElMessage.success('权限已更新')
    } else {
      await systemApi.createPermission(itemForm)
      ElMessage.success('权限已创建')
    }
    itemDialogVisible.value = false
    await permissions.load()
  } finally {
    itemSaving.value = false
  }
}

async function removePermission(row: SysPermission): Promise<void> {
  try {
    await ElMessageBox.confirm(`删除权限 ${row.permKey}？`, '删除权限', { type: 'warning' })
    await systemApi.deletePermission(row.id)
    ElMessage.success('权限已删除')
    await permissions.load()
  } catch {
    // 用户取消或 409 冲突
  }
}
</script>

<template>
  <div class="page-wrap">
    <div class="toolbar iot-panel">
      <div class="toolbar-left"><span class="toolbar-title">角色与权限</span></div>
      <div class="toolbar-right">
        <el-button size="small" :loading="roles.loading.value || permissions.loading.value" @click="activeTab === 'roles' ? roles.load() : permissions.load()">刷新</el-button>
      </div>
    </div>

    <div class="iot-panel">
      <el-tabs v-model="activeTab" class="role-tabs">
        <el-tab-pane label="角色管理" name="roles">
          <div v-if="can.roleAdd" class="tab-toolbar">
            <el-button type="primary" size="small" @click="openCreateRole">新增角色</el-button>
          </div>
          <el-table :data="roles.records.value" v-loading="roles.loading.value" size="small">
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="roleName" label="角色名称" min-width="140" />
            <el-table-column prop="roleKey" label="角色标识" min-width="140" />
            <el-table-column label="操作" width="230" fixed="right">
              <template #default="{ row }">
                <el-button v-if="can.assignPerm" link type="primary" size="small" @click="openAssignPermissions(row)">分配权限</el-button>
                <el-button v-if="can.roleUpdate" link type="primary" size="small" @click="openEditRole(row)">编辑</el-button>
                <el-button v-if="can.roleDelete" link type="danger" size="small" @click="removeRole(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-bar">
            <el-pagination
              v-model:current-page="roles.page.value"
              v-model:page-size="roles.size.value"
              :total="roles.total.value"
              layout="total, prev, pager, next"
              @current-change="roles.load()"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="权限项" name="permissions">
          <div v-if="can.permAdd" class="tab-toolbar">
            <el-button type="primary" size="small" @click="openCreatePermission">新增权限</el-button>
          </div>
          <el-table :data="permissions.records.value" v-loading="permissions.loading.value" size="small">
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="permKey" label="权限标识" min-width="160" />
            <el-table-column prop="permName" label="权限名称" min-width="160" />
            <el-table-column label="状态" width="80"><template #default="{ row }">{{ row.status === 1 ? '启用' : '停用' }}</template></el-table-column>
            <el-table-column label="创建时间" width="155"><template #default="{ row }"><span class="mono muted">{{ formatTime(row.createdAt) }}</span></template></el-table-column>
            <el-table-column label="操作" width="140" fixed="right">
              <template #default="{ row }">
                <el-button v-if="can.permUpdate" link type="primary" size="small" @click="openEditPermission(row)">编辑</el-button>
                <el-button v-if="can.permDelete" link type="danger" size="small" @click="removePermission(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-bar">
            <el-pagination
              v-model:current-page="permissions.page.value"
              v-model:page-size="permissions.size.value"
              :total="permissions.total.value"
              layout="total, prev, pager, next"
              @current-change="permissions.load()"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-dialog v-model="roleDialogVisible" :title="editingRoleId ? '编辑角色' : '新增角色'" width="400px">
      <el-form :model="roleForm" label-width="90px">
        <el-form-item label="角色名称" required><el-input v-model="roleForm.roleName" /></el-form-item>
        <el-form-item label="角色标识" required><el-input v-model="roleForm.roleKey" placeholder="字母/数字/下划线/冒号/短横线" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roleDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="roleSaving" @click="submitRole">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="permDialogVisible" :title="`分配权限 · ${permTarget?.roleName || ''}`" width="480px">
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="后端无按角色查询已分配权限的接口，保存为全量覆盖；请勾选该角色应拥有的全部权限。"
        class="perm-alert"
      />
      <el-checkbox-group v-model="selectedPermIds" class="perm-options">
        <el-checkbox v-for="item in allPermissions" :key="item.id" :value="item.id">
          <span class="mono">{{ item.permKey }}</span>
          <span class="muted"> · {{ item.permName }}</span>
        </el-checkbox>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="permDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="permAssignSaving" @click="submitPermissions">保存分配</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="itemDialogVisible" :title="editingPermId ? '编辑权限' : '新增权限'" width="420px">
      <el-form :model="itemForm" label-width="90px">
        <el-form-item label="权限标识" required>
          <el-input v-model="itemForm.permKey" :disabled="Boolean(editingPermId)" />
        </el-form-item>
        <el-form-item label="权限名称" required><el-input v-model="itemForm.permName" /></el-form-item>
        <el-form-item label="状态"><el-switch v-model="itemForm.status" :active-value="1" :inactive-value="0" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="itemDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="itemSaving" @click="submitPermission">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
@use '@/styles/page' as *;

.role-tabs {
  padding: 0 12px;
}

.perm-alert {
  margin-bottom: 12px;
}

.perm-options {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 380px;
  overflow: auto;
}
</style>
