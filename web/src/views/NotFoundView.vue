<template>
  <main class="not-found">
    <p class="brand-mark">ShyID</p>
    <h1>这里没有停靠的页面</h1>
    <p class="muted">地址可能写错了，或者页面已经离港。</p>
    <RouterLink class="btn btn-primary" to="/me">回到我的 ShyID</RouterLink>
  </main>
</template>

<style scoped>
.not-found {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  justify-content: center;
  gap: var(--space-4);
  min-height: 100vh;
  padding: var(--space-8);
}

.not-found h1 {
  font-family: var(--font-display);
  font-size: 34px;
  font-weight: 400;
}
</style>
