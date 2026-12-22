<script setup lang="ts">
import { Alert, AlertTitle, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Building2, ArrowRight } from 'lucide-vue-next'
</script>

<template>
  <Alert class="border-status-warning/40 bg-status-warning-bg/40 text-foreground" data-testid="missing-operator-profile-alert">
    <Building2 class="w-4 h-4 text-status-warning" />
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3 w-full">
      <div class="space-y-1">
        <AlertTitle class="text-sm font-bold">Tài khoản chưa có hồ sơ Nhà xe</AlertTitle>
        <AlertDescription class="text-xs text-muted-foreground">
          Vui lòng đăng ký hoặc cập nhật hồ sơ Nhà xe và chờ Quản trị viên phê duyệt trước khi sử dụng các chức năng vận hành.
        </AlertDescription>
      </div>
      <Button as-child size="sm" class="self-start sm:self-center flex-shrink-0">
        <router-link to="/operator/profile" class="inline-flex items-center gap-1.5">
          <span>Đi tới Hồ sơ Nhà xe</span>
          <ArrowRight class="w-3.5 h-3.5" />
        </router-link>
      </Button>
    </div>
  </Alert>
</template>
