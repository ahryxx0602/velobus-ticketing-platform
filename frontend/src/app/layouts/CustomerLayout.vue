<script setup>
import { ref, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/modules/auth/store'
import { useLayoutWidth } from '@/shared/composables/useLayoutWidth'
import NotificationCenter from '@/shared/components/NotificationCenter.vue'
import ThemeCustomizer from '@/shared/components/ThemeCustomizer.vue'
import BrandMark from '@/shared/components/BrandMark.vue'
import { Button } from '@/components/ui/button'
import {
  Sheet,
  SheetTrigger,
  SheetContent,
  SheetHeader,
  SheetTitle
} from '@/components/ui/sheet'
import {
  DropdownMenu,
  DropdownMenuTrigger,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator
} from '@/components/ui/dropdown-menu'
import {
  Bus,
  Ticket,
  User,
  LogOut,
  Building2,
  Shield,
  Menu,
  Paintbrush,
  History,
  ChevronDown
} from 'lucide-vue-next'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const { containerClass } = useLayoutWidth()
const isMobileOpen = ref(false)
const isThemeCustomizerOpen = ref(false)

const isFullBleed = computed(() => Boolean(route.meta?.fullBleed))
const userInitial = computed(() => (auth.user?.username || 'U')[0].toUpperCase())

const navLinkClass =
  'relative px-3 py-2 rounded-[10px] text-sm font-medium text-muted-foreground hover:bg-muted hover:text-foreground transition-colors'

function handleLogout() {
  auth.logout()
  router.push('/login')
}
</script>

<template>
  <div class="min-h-screen flex flex-col bg-background text-foreground transition-colors duration-200">
    <header class="sticky top-0 z-30 border-b border-border/70 bg-background/80 backdrop-blur-xl backdrop-saturate-150">
      <div class="max-w-7xl mx-auto w-full px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
        <div class="flex items-center gap-8 min-w-0">
          <router-link to="/" class="flex items-center gap-2.5 text-[19px] font-extrabold tracking-[-0.03em] text-foreground">
            <BrandMark :size="30" />
            <span>VeloBus</span>
          </router-link>

          <nav aria-label="Điều hướng chính" class="hidden md:flex items-center gap-0.5">
            <router-link to="/" :class="navLinkClass" exact-active-class="!text-foreground bg-muted">
              Tìm & Đặt vé
            </router-link>
            <router-link to="/search" :class="navLinkClass" active-class="!text-foreground bg-muted">
              Lịch chạy
            </router-link>
            <router-link
              v-if="auth.isAuthenticated && auth.isCustomer"
              to="/my-bookings"
              :class="navLinkClass"
              active-class="!text-foreground bg-muted"
            >
              Vé của tôi
            </router-link>
          </nav>
        </div>

        <div class="flex items-center gap-1.5 sm:gap-2">
          <NotificationCenter v-if="auth.isAuthenticated" />

          <Button
            variant="ghost"
            size="sm"
            class="h-9 w-9 p-0 text-muted-foreground hover:text-foreground"
            @click="isThemeCustomizerOpen = true"
            title="Tùy biến giao diện (Theme Customizer)"
          >
            <Paintbrush class="w-4 h-4" />
            <span class="sr-only">Tùy biến giao diện</span>
          </Button>

          <router-link
            v-if="auth.isOperator"
            to="/operator"
            class="hidden sm:inline-flex h-9 items-center gap-1.5 rounded-[10px] border border-border px-3 text-[13px] font-semibold text-foreground hover:bg-muted transition-colors"
          >
            <Building2 class="w-4 h-4 text-primary" />
            <span>Portal Nhà xe</span>
          </router-link>

          <router-link
            v-if="auth.isAdmin"
            to="/admin"
            class="hidden sm:inline-flex h-9 items-center gap-1.5 rounded-[10px] border border-border px-3 text-[13px] font-semibold text-foreground hover:bg-muted transition-colors"
          >
            <Shield class="w-4 h-4 text-primary" />
            <span>Portal Admin</span>
          </router-link>

          <template v-if="!auth.isAuthenticated">
            <router-link
              to="/login"
              class="hidden sm:inline-flex h-10 items-center rounded-[10px] px-4 text-sm font-semibold text-foreground hover:bg-muted transition-colors"
            >
              Đăng nhập
            </router-link>
            <router-link
              to="/register"
              class="inline-flex h-10 items-center rounded-[10px] bg-primary px-4 text-sm font-semibold text-primary-foreground shadow-glow hover:bg-primary/90 transition-colors"
            >
              Đăng ký
            </router-link>
          </template>

          <DropdownMenu v-else>
            <DropdownMenuTrigger as-child>
              <Button variant="outline" size="sm" class="h-10 gap-2 pl-1.5 pr-2.5 rounded-full">
                <span class="w-7 h-7 rounded-full bg-foreground text-background flex items-center justify-center font-bold text-xs">
                  {{ userInitial }}
                </span>
                <span class="text-[13px] font-semibold hidden sm:inline-block max-w-[120px] truncate">
                  {{ auth.user?.username || 'Hồ sơ' }}
                </span>
                <ChevronDown class="w-3.5 h-3.5 text-muted-foreground" />
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" class="w-60">
              <div class="px-2.5 py-2">
                <p class="text-sm font-semibold text-foreground">{{ auth.user?.username || 'Hành khách' }}</p>
                <p class="text-xs text-muted-foreground truncate">{{ auth.user?.email || 'user@velobus.vn' }}</p>
              </div>
              <DropdownMenuSeparator />
              <DropdownMenuItem as-child>
                <router-link to="/profile">
                  <User class="w-4 h-4 text-muted-foreground" />
                  <span>Thông tin tài khoản</span>
                </router-link>
              </DropdownMenuItem>
              <DropdownMenuItem as-child>
                <router-link to="/my-bookings">
                  <Ticket class="w-4 h-4 text-muted-foreground" />
                  <span>Vé xe của tôi</span>
                </router-link>
              </DropdownMenuItem>
              <DropdownMenuItem as-child>
                <router-link to="/my-activity">
                  <History class="w-4 h-4 text-muted-foreground" />
                  <span>Lịch sử hoạt động</span>
                </router-link>
              </DropdownMenuItem>
              <DropdownMenuSeparator />
              <DropdownMenuItem class="text-destructive focus:bg-destructive/10 focus:text-destructive" @click="handleLogout">
                <LogOut class="w-4 h-4" />
                <span>Đăng xuất</span>
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>

          <Sheet v-model:open="isMobileOpen">
            <SheetTrigger as-child>
              <Button variant="ghost" size="sm" class="md:hidden h-10 w-10 p-0">
                <Menu class="h-5 w-5" />
                <span class="sr-only">Mở menu điều hướng</span>
              </Button>
            </SheetTrigger>
            <SheetContent side="right" class="w-72 p-0 flex flex-col">
              <SheetHeader class="h-16 px-5 border-b border-border flex flex-row items-center text-left space-y-0">
                <div class="flex items-center gap-2.5">
                  <BrandMark :size="28" />
                  <SheetTitle class="text-base font-extrabold tracking-tight text-foreground">VeloBus</SheetTitle>
                </div>
              </SheetHeader>
              <nav aria-label="Điều hướng di động" class="p-3 space-y-1 flex-1 overflow-y-auto">
                <router-link
                  to="/"
                  @click="isMobileOpen = false"
                  class="flex items-center gap-3 px-3 py-3 rounded-[10px] text-sm font-medium text-foreground hover:bg-muted"
                >
                  <Bus class="w-[18px] h-[18px] text-primary" />
                  <span>Tìm & Đặt vé</span>
                </router-link>
                <router-link
                  to="/my-bookings"
                  v-if="auth.isAuthenticated && auth.isCustomer"
                  @click="isMobileOpen = false"
                  class="flex items-center gap-3 px-3 py-3 rounded-[10px] text-sm font-medium text-foreground hover:bg-muted"
                >
                  <Ticket class="w-[18px] h-[18px] text-primary" />
                  <span>Vé của tôi</span>
                </router-link>
                <router-link
                  to="/my-activity"
                  v-if="auth.isAuthenticated"
                  @click="isMobileOpen = false"
                  class="flex items-center gap-3 px-3 py-3 rounded-[10px] text-sm font-medium text-foreground hover:bg-muted"
                >
                  <History class="w-[18px] h-[18px] text-primary" />
                  <span>Lịch sử hoạt động</span>
                </router-link>

                <div v-if="auth.isOperator || auth.isAdmin" class="pt-2 mt-2 border-t border-border space-y-1">
                  <router-link
                    v-if="auth.isOperator"
                    to="/operator"
                    @click="isMobileOpen = false"
                    class="flex items-center gap-3 px-3 py-3 rounded-[10px] text-sm font-medium text-foreground hover:bg-muted"
                  >
                    <Building2 class="w-[18px] h-[18px] text-primary" />
                    <span>Portal Nhà xe</span>
                  </router-link>
                  <router-link
                    v-if="auth.isAdmin"
                    to="/admin"
                    @click="isMobileOpen = false"
                    class="flex items-center gap-3 px-3 py-3 rounded-[10px] text-sm font-medium text-foreground hover:bg-muted"
                  >
                    <Shield class="w-[18px] h-[18px] text-primary" />
                    <span>Portal Quản trị Admin</span>
                  </router-link>
                </div>
              </nav>
              <div v-if="!auth.isAuthenticated" class="p-4 border-t border-border">
                <router-link
                  to="/login"
                  @click="isMobileOpen = false"
                  class="flex h-11 items-center justify-center rounded-[10px] bg-primary text-sm font-semibold text-primary-foreground"
                >
                  Đăng nhập / Đăng ký
                </router-link>
              </div>
            </SheetContent>
          </Sheet>
        </div>
      </div>
    </header>

    <main class="flex-1">
      <router-view v-if="isFullBleed" />
      <div v-else :class="containerClass">
        <router-view />
      </div>
    </main>

    <footer class="bg-[#0B0E11] text-[#9AA1AB] pt-14 pb-10 dark:border-t dark:border-border">
      <div class="max-w-7xl mx-auto w-full px-4 sm:px-6">
        <div class="flex flex-col lg:flex-row justify-between gap-10">
          <div class="max-w-xs space-y-4">
            <div class="flex items-center gap-2.5 text-lg font-extrabold tracking-tight text-white">
              <svg width="28" height="28" viewBox="0 0 30 30" aria-hidden="true"><rect width="30" height="30" rx="9" fill="#fff" /><path d="M8 11 L15 20 L22 11" stroke="#101418" stroke-width="2.6" fill="none" stroke-linecap="round" stroke-linejoin="round" /><circle cx="22" cy="11" r="2.4" fill="#D63F18" /></svg>
              <span>VeloBus</span>
            </div>
            <p class="text-sm leading-relaxed">
              Đặt vé xe khách liên tỉnh, chọn ghế trên sơ đồ thật, thanh toán qua VNPay.
            </p>
          </div>
          <div class="grid grid-cols-2 sm:grid-cols-3 gap-10 text-sm">
            <div class="space-y-3">
              <h4 class="font-semibold text-white">Hành khách</h4>
              <ul class="space-y-2.5">
                <li><router-link to="/" class="hover:text-white transition-colors">Tìm chuyến xe</router-link></li>
                <li><router-link to="/my-bookings" class="hover:text-white transition-colors">Tra cứu vé đã đặt</router-link></li>
                <li><router-link to="/login" class="hover:text-white transition-colors">Đăng nhập tài khoản</router-link></li>
              </ul>
            </div>
            <div class="space-y-3">
              <h4 class="font-semibold text-white">Đối tác nhà xe</h4>
              <ul class="space-y-2.5">
                <li><router-link to="/operator" class="hover:text-white transition-colors">Portal quản trị đội xe</router-link></li>
                <li><router-link to="/operator/trips" class="hover:text-white transition-colors">Lập lịch chuyến xe</router-link></li>
                <li><router-link to="/operator" class="hover:text-white transition-colors">Ví ký quỹ</router-link></li>
              </ul>
            </div>
            <div class="space-y-3">
              <h4 class="font-semibold text-white">Hỗ trợ</h4>
              <p class="leading-relaxed">Vé điện tử có mã QR. Hoàn vé theo chính sách của từng nhà xe.</p>
            </div>
          </div>
        </div>

        <div class="mt-12 pt-6 border-t border-white/10 flex flex-col sm:flex-row items-center justify-between gap-3 text-[13px]">
          <p>© 2026 VeloBus. Đặt vé xe khách liên tỉnh toàn quốc.</p>
          <div class="flex items-center gap-5">
            <span class="hover:text-white cursor-pointer transition-colors">Điều khoản dịch vụ</span>
            <span class="hover:text-white cursor-pointer transition-colors">Chính sách bảo mật</span>
          </div>
        </div>
      </div>
    </footer>

    <ThemeCustomizer v-model="isThemeCustomizerOpen" :show-floating-trigger="false" />
  </div>
</template>
