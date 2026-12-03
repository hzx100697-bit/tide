<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()

const form = ref({ username: '', password: '', confirm: '', phone: '' })
const loading = ref(false)

async function submit() {
  if (!/^[a-zA-Z0-9_]{4,24}$/.test(form.value.username)) {
    ElMessage.warning('用户名须为 4~24 位字母、数字或下划线')
    return
  }
  if (form.value.password.length < 8) {
    ElMessage.warning('密码至少 8 位')
    return
  }
  if (form.value.password !== form.value.confirm) {
    ElMessage.warning('两次输入的密码不一致')
    return
  }
  loading.value = true
  try {
    await auth.register({
      username: form.value.username,
      password: form.value.password,
      phone: form.value.phone || undefined
    })
    router.replace('/dashboard')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <div class="panel">
      <h1>创建账号</h1>
      <p class="sub">数据默认仅你可见，可随时导出或删除</p>

      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="用户名">
          <el-input v-model="form.username" placeholder="4~24 位字母、数字或下划线" size="large" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" placeholder="至少 8 位" size="large" show-password />
        </el-form-item>
        <el-form-item label="确认密码">
          <el-input v-model="form.confirm" type="password" placeholder="再输入一次" size="large" show-password />
        </el-form-item>
        <el-form-item label="手机号（可选）">
          <el-input v-model="form.phone" placeholder="用于找回密码" size="large" />
        </el-form-item>
        <el-button type="primary" size="large" class="submit" :loading="loading" @click="submit">
          注册并登录
        </el-button>
      </el-form>

      <div class="foot">
        已有账号？
        <RouterLink to="/login">登录</RouterLink>
      </div>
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
  max-width: 400px;
  padding: var(--tide-space-5);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
  box-shadow: 0 12px 40px rgb(0 0 0 / 8%);
}

h1 {
  margin: 0 0 4px;
  font-size: var(--tide-font-xl);
  color: var(--tide-primary);
}

.sub {
  margin: 0 0 var(--tide-space-4);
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
</style>
