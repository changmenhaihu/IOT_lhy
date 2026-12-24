<template>
  <div class="iot-panel forbidden">
    <div class="forbidden-code mono">403</div>
    <div class="forbidden-title">无访问权限</div>
    <p>当前账号未被授予访问该页面的权限，请联系管理员分配角色权限。</p>
    <el-button type="primary" @click="$router.replace('/dashboard')">返回看板</el-button>
  </div>
</template>

<style scoped lang="scss">
.forbidden {
  padding: 60px 20px;
  text-align: center;
}
.forbidden-code {
  font-size: 42px;
  color: var(--iot-warn);
}
.forbidden-title {
  margin: 8px 0;
  font-size: 16px;
}
.forbidden p {
  margin: 0 0 20px;
  color: var(--iot-muted);
}
</style>
