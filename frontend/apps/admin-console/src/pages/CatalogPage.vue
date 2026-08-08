<script setup lang="ts">
/**
 * 产品目录：产品、套餐与价格。
 *
 * 金额以分为单位保存，页面输入按元展示并换算；所有数据来自目录服务。
 */
import { computed, onMounted, ref } from "vue";
import {
  createPlan,
  createPrice,
  createProduct,
  getProductDetail,
  getProducts,
  getTenants,
} from "@barezen/api-client";
import type { ProductDetailView, ProductView, TenantView } from "@barezen/shared-types";
import { PlatformApiError, formatMinorAmount, minorUnitFactor } from "@barezen/shared-utils";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "error">("loading");
const tenants = ref<TenantView[]>([]);
const tenantId = ref("");
const products = ref<ProductView[]>([]);
const productPage = ref(0);
const productPageSize = 20;
const detail = ref<ProductDetailView | null>(null);
const errorMessage = ref("");

const productCode = ref("");
const productName = ref("");
const productDescription = ref("");
const planProductId = ref("");
const planCode = ref("");
const planName = ref("");
const planInterval = ref("MONTH");
const planIntervalCount = ref(1);
const pricePlanId = ref("");
const priceCurrency = ref("CNY");
const priceYuan = ref("99.00");
const priceType = ref("RECURRING");
const submitting = ref(false);

const selectedPlans = computed(() => detail.value?.plans ?? []);

function token(): string | undefined {
  return readSession()?.accessToken;
}

async function load(): Promise<void> {
  state.value = "loading";
  try {
    if (!tenantId.value) {
      tenants.value = await getTenants(apiBase, token());
      tenantId.value = tenants.value[0]?.id ?? "";
    }
    if (!tenantId.value) {
      products.value = [];
      state.value = "ready";
      return;
    }
    products.value = await getProducts(
      apiBase, tenantId.value, token(), productPage.value, productPageSize);
    state.value = "ready";
    if (!planProductId.value && products.value.length > 0) {
      planProductId.value = products.value[0].id;
    }
  } catch {
    state.value = "error";
  }
}

async function changeTenant(): Promise<void> {
  productPage.value = 0;
  planProductId.value = "";
  pricePlanId.value = "";
  detail.value = null;
  await load();
}

async function changeProductPage(delta: number): Promise<void> {
  const next = productPage.value + delta;
  if (next < 0) {
    return;
  }
  productPage.value = next;
  await load();
}

async function showDetail(productId: string): Promise<void> {
  try {
    detail.value = await getProductDetail(apiBase, tenantId.value, productId, token());
    if (detail.value.plans.length > 0) {
      pricePlanId.value = detail.value.plans[0].plan.id;
    }
  } catch {
    errorMessage.value = "产品详情加载失败";
  }
}

async function submitProduct(): Promise<void> {
  errorMessage.value = "";
  submitting.value = true;
  try {
    await createProduct(
      apiBase,
      tenantId.value,
      {
        code: productCode.value.trim(),
        name: productName.value.trim(),
        description: productDescription.value.trim() || undefined,
      },
      token(),
    );
    productCode.value = "";
    productName.value = "";
    productDescription.value = "";
    productPage.value = 0;
    await load();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "创建失败";
  } finally {
    submitting.value = false;
  }
}

async function submitPlan(): Promise<void> {
  errorMessage.value = "";
  if (!planProductId.value) {
    errorMessage.value = "请先创建产品";
    return;
  }
  submitting.value = true;
  try {
    await createPlan(
      apiBase,
      tenantId.value,
      planProductId.value,
      {
        code: planCode.value.trim(),
        name: planName.value.trim(),
        billingInterval: planInterval.value,
        intervalCount: planIntervalCount.value,
      },
      token(),
    );
    planCode.value = "";
    planName.value = "";
    await load();
    await showDetail(planProductId.value);
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "创建套餐失败";
  } finally {
    submitting.value = false;
  }
}

async function submitPrice(): Promise<void> {
  errorMessage.value = "";
  if (!pricePlanId.value) {
    errorMessage.value = "请先创建套餐";
    return;
  }
  const yuan = Number(priceYuan.value);
  if (!Number.isFinite(yuan) || yuan <= 0) {
    errorMessage.value = "价格必须大于 0";
    return;
  }
  submitting.value = true;
  try {
    await createPrice(
      apiBase,
      tenantId.value,
      pricePlanId.value,
      {
        currency: priceCurrency.value.trim().toUpperCase(),
        unitAmount: Math.round(yuan * minorUnitFactor(priceCurrency.value.trim().toUpperCase())),
        type: priceType.value,
      },
      token(),
    );
    if (detail.value) {
      await showDetail(detail.value.product.id);
    }
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "创建价格失败";
  } finally {
    submitting.value = false;
  }
}

function formatAmount(amount: number, currency: string): string {
  return formatMinorAmount(amount, currency);
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}

onMounted(load);
</script>

<template>
  <section>
    <h1 class="page-title">产品目录</h1>
    <p class="page-note">产品、套餐与价格保存在 catalog_db，价格单位为分；目录按租户隔离。</p>

    <div class="catalog-toolbar">
      <label class="catalog-toolbar__field">
        <span>租户</span>
        <select v-model="tenantId" required @change="changeTenant">
          <option value="" disabled>选择租户</option>
          <option v-for="tenant in tenants" :key="tenant.id" :value="tenant.id">
            {{ tenant.name }}（{{ tenant.slug }}）
          </option>
        </select>
      </label>
    </div>

    <div class="catalog-grid">
      <form class="catalog-form" @submit.prevent="submitProduct">
        <h2>新建产品</h2>
        <input v-model="productCode" required pattern="[a-z][a-z0-9-]{1,48}" placeholder="starter" />
        <input v-model="productName" required maxlength="100" placeholder="Starter" />
        <input v-model="productDescription" maxlength="500" placeholder="产品说明（可选）" />
        <button type="submit" :disabled="submitting">创建产品</button>
      </form>

      <form class="catalog-form" @submit.prevent="submitPlan">
        <h2>新建套餐</h2>
        <select v-model="planProductId" required>
          <option value="" disabled>选择产品</option>
          <option v-for="product in products" :key="product.id" :value="product.id">
            {{ product.name }}
          </option>
        </select>
        <input v-model="planCode" required pattern="[a-z][a-z0-9-]{1,48}" placeholder="monthly" />
        <input v-model="planName" required maxlength="100" placeholder="月度套餐" />
        <div class="catalog-form__row">
          <select v-model="planInterval">
            <option value="MONTH">月</option>
            <option value="YEAR">年</option>
          </select>
          <input v-model.number="planIntervalCount" type="number" min="1" max="12" />
        </div>
        <button type="submit" :disabled="submitting">创建套餐</button>
      </form>

      <form class="catalog-form" @submit.prevent="submitPrice">
        <h2>新建价格</h2>
        <select v-model="pricePlanId" required>
          <option value="" disabled>选择套餐</option>
          <option v-for="item in selectedPlans" :key="item.plan.id" :value="item.plan.id">
            {{ item.plan.name }}
          </option>
        </select>
        <div class="catalog-form__row">
          <input v-model="priceCurrency" required maxlength="3" placeholder="CNY" />
          <input v-model="priceYuan" required type="number" min="0.01" step="0.01" />
        </div>
        <select v-model="priceType">
          <option value="RECURRING">周期订阅</option>
          <option value="ONE_TIME">一次性</option>
        </select>
        <button type="submit" :disabled="submitting">创建价格</button>
      </form>
    </div>

    <p v-if="errorMessage" class="form-error" role="alert">{{ errorMessage }}</p>

    <StateBlock v-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="产品加载失败" @retry="load" />
    <StateBlock v-else-if="products.length === 0" kind="empty" title="暂无产品" />
    <table v-else class="data-table">
      <thead>
        <tr>
          <th scope="col">产品</th>
          <th scope="col">编码</th>
          <th scope="col">状态</th>
          <th scope="col">创建时间</th>
          <th scope="col">操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="product in products" :key="product.id">
          <td data-label="产品">{{ product.name }}</td>
          <td data-label="编码">{{ product.code }}</td>
          <td data-label="状态"><StatusLabel :status="product.status" :labels="{ ACTIVE: '生效中', ARCHIVED: '已归档' }" /></td>
          <td data-label="创建时间">{{ formatTime(product.createdAt) }}</td>
          <td data-label="操作">
            <button class="link-button" type="button" @click="showDetail(product.id)">查看详情</button>
          </td>
        </tr>
      </tbody>
    </table>
    <div v-if="products.length > 0 || productPage > 0" class="pager">
      <button type="button" :disabled="productPage === 0" @click="changeProductPage(-1)">
        上一页
      </button>
      <span>第 {{ productPage + 1 }} 页</span>
      <button
        type="button"
        :disabled="products.length < productPageSize"
        @click="changeProductPage(1)"
      >
        下一页
      </button>
    </div>

    <section v-if="detail" class="detail">
      <h2 class="detail__title">{{ detail.product.name }} 的套餐</h2>
      <StateBlock v-if="detail.plans.length === 0" kind="empty" title="尚未配置套餐" />
      <article v-for="item in detail.plans" :key="item.plan.id" class="plan">
        <header class="plan__header">
          <strong>{{ item.plan.name }}</strong>
          <span>{{ item.plan.code }} · 每 {{ item.plan.intervalCount }} {{ item.plan.billingInterval === "YEAR" ? "年" : "月" }}</span>
        </header>
        <ul v-if="item.prices.length > 0" class="plan__prices">
          <li v-for="price in item.prices" :key="price.id">
            {{ formatAmount(price.unitAmount, price.currency) }} · {{ price.type }}
          </li>
        </ul>
        <p v-else class="plan__empty">尚未配置价格</p>
      </article>
    </section>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-1);
  font-size: var(--bz-text-xl);
  font-weight: 600;
}

.page-note {
  margin: 0 0 var(--bz-space-4);
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}

.pager {
  display: flex;
  align-items: center;
  gap: var(--bz-space-3);
  margin-top: var(--bz-space-3);
  font-size: var(--bz-text-sm);
}

.catalog-toolbar {
  display: flex;
  gap: var(--bz-space-3);
  margin-bottom: var(--bz-space-4);
}

.catalog-toolbar__field {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.catalog-toolbar__field select {
  height: 34px;
  min-width: 260px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  font-size: var(--bz-text-sm);
}

.catalog-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: var(--bz-space-3);
  margin-bottom: var(--bz-space-4);
}

.catalog-form {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-2);
  padding: var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
}

.catalog-form h2 {
  margin: 0 0 var(--bz-space-1);
  font-size: var(--bz-text-base);
}

.catalog-form input,
.catalog-form select {
  height: 34px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-sm);
}

.catalog-form__row {
  display: flex;
  gap: var(--bz-space-2);
}

.catalog-form__row input,
.catalog-form__row select {
  flex: 1;
  min-width: 0;
}

.catalog-form button,
.link-button {
  height: 34px;
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-accent);
  color: #ffffff;
  cursor: pointer;
}

.link-button {
  height: auto;
  padding: var(--bz-space-1) var(--bz-space-2);
  background: none;
  color: var(--bz-color-accent);
  font-size: var(--bz-text-sm);
}

.form-error {
  margin: 0 0 var(--bz-space-3);
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  background: var(--bz-color-bg);
  border: var(--bz-border-width) solid var(--bz-color-border);
}

.data-table th,
.data-table td {
  padding: var(--bz-space-2) var(--bz-space-3);
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
  text-align: left;
  font-size: var(--bz-text-sm);
}

.detail {
  margin-top: var(--bz-space-4);
}

.detail__title {
  font-size: var(--bz-text-lg);
  margin: 0 0 var(--bz-space-2);
}

.plan {
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  padding: var(--bz-space-3);
  margin-bottom: var(--bz-space-2);
  background: var(--bz-color-bg);
}

.plan__header {
  display: flex;
  justify-content: space-between;
  gap: var(--bz-space-2);
  font-size: var(--bz-text-sm);
}

.plan__prices {
  margin: var(--bz-space-2) 0 0;
  padding-left: var(--bz-space-4);
  font-size: var(--bz-text-sm);
}

.plan__empty {
  margin: var(--bz-space-2) 0 0;
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}

@media (max-width: 720px) {
  .data-table thead {
    display: none;
  }

  .data-table tr {
    display: block;
    border-bottom: var(--bz-border-width) solid var(--bz-color-border);
    padding: var(--bz-space-2) 0;
  }

  .data-table td {
    display: flex;
    justify-content: space-between;
    border: none;
  }

  .data-table td::before {
    content: attr(data-label);
    color: var(--bz-color-text-secondary);
  }
}
</style>
