<template>
  <div class="checkout-shell">
    <RouterView />
  </div>
</template>

<style scoped>
/**
 * 结账外壳：无侧边栏、无后台导航，突出结账内容本身。
 */
.checkout-shell {
  min-height: 100vh;
  display: flex;
  justify-content: center;
  background: var(--bz-color-bg-subtle);
}
</style>
