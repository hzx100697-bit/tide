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
  } catch {
    // 具体错误（账号或密码不对）已由请求拦截器提示，这里只负责不让异常冒泡，
    // 否则会出现「按钮转一下就没反应」，用户无法判断是网络问题还是密码错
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
        <span class="foot-label">还没有账号？</span>
        <RouterLink to="/register" class="link-btn">立即注册</RouterLink>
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

/*
  注册入口为什么做成按钮而不是一条带下划线的文字：

  全局 a 样式是 text-decoration: none（为了让导航项不像链接），
  结果「还没有账号？注册」在页面上就是一行灰色小字，和免责声明长一个样，
  用户根本不会去点——这就是它看起来「是摆设」的原因。

  改成一个有边框的按钮：形状本身就是「这里可以点」的暗示，
  比文字更省一次判断。同时保留 RouterLink 语义（href 可右键新开、可被搜索引擎识别）。
*/
.foot {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--tide-space-2);
  margin-top: var(--tide-space-4);
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.link-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 6px 16px;
  border: 1px solid var(--tide-primary);
  border-radius: var(--tide-radius-sm);
  font-size: var(--tide-font-sm);
  font-weight: 600;
  line-height: 1.4;
  color: var(--tide-primary);
  background: transparent;
  transition: background-color 0.15s, color 0.15s;
}

.link-btn:hover {
  color: #fff;
  background: var(--tide-primary);
}

/* 键盘 Tab 到链接时必须有可见焦点，否则纯键盘用户无法确认选中的是哪个 */
.link-btn:focus-visible {
  outline: 2px solid var(--tide-primary);
  outline-offset: 2px;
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
