<script setup lang="ts">
import { ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const form = ref({ account: '', password: '' })
const loading = ref(false)

async function submit() {
  if (!form.value.account || !form.value.password) {
    ElMessage.warning('请填写账号与密码')
    return
  }
  loading.value = true
  try {
    await auth.login(form.value.account, form.value.password)
    const redirect = (route.query.redirect as string) || '/dashboard'
    router.replace(redirect)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <div class="panel">
      <div class="head">
        <div class="mark" />
        <h1>潮汐 Tide</h1>
        <p>把情绪说清楚，比被告知更重要</p>
      </div>

      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="账号">
          <el-input
            v-model="form.account"
            placeholder="用户名或手机号"
            size="large"
            autocomplete="username"
          />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="请输入密码"
            size="large"
            show-password
            autocomplete="current-password"
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-button type="primary" size="large" class="submit" :loading="loading" @click="submit">
          登录
        </el-button>
      </el-form>

      <div class="foot">
        还没有账号？
        <RouterLink to="/register">注册</RouterLink>
      </div>

      <p class="disclaimer">
        本产品为情绪记录与 CBT 辅助工具，不提供医学诊断，不能替代专业心理咨询或治疗。
      </p>
    </div>
  </div>
</template>

<style scoped>
.auth-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: var(--tide-space-4);
  background: radial-gradient(
    circle at 30% 20%,
    color-mix(in srgb, var(--tide-accent) 16%, transparent),
    var(--tide-bg) 60%
  );
}

.panel {
  width: 100%;
  max-width: 380px;
  padding: var(--tide-space-5);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
  box-shadow: 0 12px 40px rgb(0 0 0 / 8%);
}

.head {
  text-align: center;
  margin-bottom: var(--tide-space-4);
}

.mark {
  width: 44px;
  height: 44px;
  margin: 0 auto var(--tide-space-2);
  border-radius: 50%;
  background: linear-gradient(135deg, var(--tide-primary), var(--tide-accent));
}

h1 {
  margin: 0 0 4px;
  font-size: var(--tide-font-xl);
  color: var(--tide-primary);
}

.head p {
  margin: 0;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.submit {
  width: 100%;
  margin-top: var(--tide-space-2);
}

.foot {
  margin-top: var(--tide-space-3);
  text-align: center;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.disclaimer {
  margin-top: var(--tide-space-4);
  padding-top: var(--tide-space-3);
  border-top: 1px solid var(--tide-border);
  font-size: 12px;
  line-height: 1.6;
  color: var(--tide-text-muted);
}
</style>
