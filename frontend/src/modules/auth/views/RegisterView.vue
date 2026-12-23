<script setup lang="ts">
import { ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '@/modules/auth/store'
import { resolveSafeRedirect } from '@/shared/utils/redirect'
import { Card, CardHeader, CardTitle, CardDescription, CardContent, CardFooter } from '@/components/ui/card'
import { Input, PasswordInput } from '@/components/ui/input'
import { Button } from '@/components/ui/button'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { AlertCircle } from 'lucide-vue-next'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const fullName = ref('')
const username = ref('')
const email = ref('')
const password = ref('')
const confirmPassword = ref('')
const loading = ref(false)
const errorMsg = ref('')

const errors = ref({
  fullName: '',
  username: '',
  email: '',
  password: '',
  confirmPassword: ''
})

function validateForm(): boolean {
  errors.value = {
    fullName: '',
    username: '',
    email: '',
    password: '',
    confirmPassword: ''
  }
  let isValid = true

  if (!fullName.value.trim()) {
    errors.value.fullName = 'Vui lòng nhập họ và tên'
    isValid = false
  }

  const trimmedUsername = username.value.trim()
  if (!trimmedUsername) {
    errors.value.username = 'Vui lòng nhập tên đăng nhập'
    isValid = false
  } else if (trimmedUsername.length < 4 || trimmedUsername.length > 50) {
    errors.value.username = 'Tên đăng nhập phải từ 4 đến 50 ký tự'
    isValid = false
  }

  const trimmedEmail = email.value.trim()
  if (!trimmedEmail) {
    errors.value.email = 'Vui lòng nhập email'
    isValid = false
  } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
    errors.value.email = 'Địa chỉ email không hợp lệ'
    isValid = false
  }

  if (!password.value) {
    errors.value.password = 'Vui lòng nhập mật khẩu'
    isValid = false
  } else if (password.value.length < 6) {
    errors.value.password = 'Mật khẩu phải có ít nhất 6 ký tự'
    isValid = false
  }

  if (!confirmPassword.value) {
    errors.value.confirmPassword = 'Vui lòng xác nhận mật khẩu'
    isValid = false
  } else if (confirmPassword.value !== password.value) {
    errors.value.confirmPassword = 'Mật khẩu xác nhận không khớp'
    isValid = false
  }

  return isValid
}

async function handleRegister() {
  errorMsg.value = ''
  if (!validateForm()) return

  loading.value = true
  try {
    await auth.register({
      fullName: fullName.value.trim(),
      username: username.value.trim(),
      email: email.value.trim(),
      password: password.value
    })
    const rawRedirect = typeof route.query.redirect === 'string' ? route.query.redirect : null
    const safeRedirect = resolveSafeRedirect(rawRedirect, auth.role || 'ROLE_CUSTOMER', router)
    router.push(safeRedirect || '/')
  } catch (err: any) {
    errorMsg.value =
      err?.response?.data?.message ||
      err?.message ||
      'Đăng ký thất bại. Vui lòng kiểm tra lại thông tin.'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <Card class="w-full shadow-lg border-border/80 bg-card/95 backdrop-blur">
    <CardHeader class="space-y-1 text-center pb-3">
      <CardTitle class="text-xl font-bold tracking-tight text-foreground">
        Đăng ký tài khoản VeloBus
      </CardTitle>
      <CardDescription class="text-xs text-muted-foreground">
        Tạo tài khoản mới để đặt vé nhanh chóng và quản lý hành trình của bạn
      </CardDescription>
    </CardHeader>

    <CardContent class="space-y-4">
      <form @submit.prevent="handleRegister" class="space-y-3.5" novalidate>
        <div class="space-y-1.5">
          <label for="fullName" class="block text-xs font-semibold text-foreground">
            Họ và tên <span class="text-status-danger">*</span>
          </label>
          <Input
            id="fullName"
            name="fullName"
            v-model="fullName"
            placeholder="Nguyễn Văn A"
            autocomplete="name"
            class="h-10 text-xs"
            :aria-invalid="!!errors.fullName"
            :class="errors.fullName ? 'border-status-danger focus-visible:ring-status-danger' : ''"
          />
          <p v-if="errors.fullName" class="text-[12px] text-status-danger font-medium mt-1">
            {{ errors.fullName }}
          </p>
        </div>

        <div class="space-y-1.5">
          <label for="reg-username" class="block text-xs font-semibold text-foreground">
            Tên đăng nhập <span class="text-status-danger">*</span>
          </label>
          <Input
            id="reg-username"
            name="username"
            v-model="username"
            placeholder="Tối thiểu 4 ký tự"
            autocomplete="username"
            class="h-10 text-xs"
            :aria-invalid="!!errors.username"
            :class="errors.username ? 'border-status-danger focus-visible:ring-status-danger' : ''"
          />
          <p v-if="errors.username" class="text-[12px] text-status-danger font-medium mt-1">
            {{ errors.username }}
          </p>
        </div>

        <div class="space-y-1.5">
          <label for="email" class="block text-xs font-semibold text-foreground">
            Email <span class="text-status-danger">*</span>
          </label>
          <Input
            id="email"
            name="email"
            type="email"
            v-model="email"
            placeholder="ban@example.com"
            autocomplete="email"
            class="h-10 text-xs"
            :aria-invalid="!!errors.email"
            :class="errors.email ? 'border-status-danger focus-visible:ring-status-danger' : ''"
          />
          <p v-if="errors.email" class="text-[12px] text-status-danger font-medium mt-1">
            {{ errors.email }}
          </p>
        </div>

        <div class="space-y-1.5">
          <label for="reg-password" class="block text-xs font-semibold text-foreground">
            Mật khẩu <span class="text-status-danger">*</span>
          </label>
          <PasswordInput
            id="reg-password"
            name="password"
            v-model="password"
            placeholder="Tối thiểu 6 ký tự"
            autocomplete="new-password"
            class="h-10 text-xs"
            :aria-invalid="!!errors.password"
            :class="errors.password ? 'border-status-danger focus-visible:ring-status-danger' : ''"
          />
          <p v-if="errors.password" class="text-[12px] text-status-danger font-medium mt-1">
            {{ errors.password }}
          </p>
        </div>

        <div class="space-y-1.5">
          <label for="confirmPassword" class="block text-xs font-semibold text-foreground">
            Xác nhận mật khẩu <span class="text-status-danger">*</span>
          </label>
          <PasswordInput
            id="confirmPassword"
            name="confirmPassword"
            v-model="confirmPassword"
            placeholder="Nhập lại mật khẩu"
            autocomplete="new-password"
            class="h-10 text-xs"
            :aria-invalid="!!errors.confirmPassword"
            :class="errors.confirmPassword ? 'border-status-danger focus-visible:ring-status-danger' : ''"
          />
          <p v-if="errors.confirmPassword" class="text-[12px] text-status-danger font-medium mt-1">
            {{ errors.confirmPassword }}
          </p>
        </div>

        <Alert v-if="errorMsg" variant="destructive" class="py-2.5 px-3">
          <AlertCircle class="h-4 w-4 text-status-danger" />
          <AlertDescription class="text-xs text-status-danger font-medium">
            {{ errorMsg }}
          </AlertDescription>
        </Alert>

        <Button
          type="submit"
          :disabled="loading"
          :loading="loading"
          class="w-full h-10 text-xs font-semibold shadow-xs"
        >
          <span>{{ loading ? 'Đang tạo tài khoản...' : 'Đăng ký' }}</span>
        </Button>
      </form>
    </CardContent>

    <CardFooter class="pt-0 pb-4 text-center justify-center">
      <p class="text-xs text-muted-foreground">
        Đã có tài khoản?
        <router-link
          :to="route.query.redirect ? { path: '/login', query: { redirect: route.query.redirect } } : '/login'"
          class="font-semibold text-primary hover:underline ml-1"
        >
          Đăng nhập
        </router-link>
      </p>
    </CardFooter>
  </Card>
</template>
