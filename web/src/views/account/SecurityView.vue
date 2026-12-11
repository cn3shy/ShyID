<script setup lang="ts">
import AccountLayout from '@/layouts/AccountLayout.vue'
</script>

<template>
  <AccountLayout>
    <section class="identity-band">
      <h1>安全</h1>
      <p class="form-sub">管理密码、两步验证和登录设备。</p>
    </section>

    <section class="security-row">
      <div>
        <h2>密码</h2>
        <p class="muted small">修改密码后，其他设备上的登录会被撤销。</p>
      </div>
      <RouterLink class="security-link" to="/change-password">
        <el-button>修改密码</el-button>
      </RouterLink>
    </section>

    <section class="security-row">
      <div>
        <h2>两步验证</h2>
        <p class="muted small">TOTP 会在 S1-M2 接入；当前先用密码保护账户。</p>
      </div>
      <el-tag effect="plain" size="small">即将开放</el-tag>
    </section>

    <section class="security-row">
      <div>
        <h2>登录设备</h2>
        <p class="muted small">看到不认识的设备，撤销它并修改密码。</p>
      </div>
      <RouterLink class="security-link" to="/sessions">
        <el-button>查看设备</el-button>
      </RouterLink>
    </section>
  </AccountLayout>
</template>

<style scoped>
.security-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  padding: var(--space-5) 0;
  border-bottom: 1px solid var(--color-line);
}

.security-row h2 {
  font-size: 18px;
  font-weight: 600;
}

.security-link {
  text-decoration: none;
}

.security-link:hover {
  text-decoration: none;
}
</style>
