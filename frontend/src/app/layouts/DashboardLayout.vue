<script setup>
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/modules/auth/store'
import { useLayoutWidth } from '@/shared/composables/useLayoutWidth'
import LayoutWidthSwitcher from '@/shared/components/LayoutWidthSwitcher.vue'
import NotificationCenter from '@/shared/components/NotificationCenter.vue'
import ThemeCustomizer from '@/shared/components/ThemeCustomizer.vue'
import BrandMark from '@/shared/components/BrandMark.vue'
import { Button } from '@/components/ui/button'
import {
  Sheet,
  SheetTrigger,
  SheetContent,
  SheetHeader,
  SheetTitle,
  SheetClose
} from '@/components/ui/sheet'
import {
  DropdownMenu,
  DropdownMenuTrigger,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator
} from '@/components/ui/dropdown-menu'
import {
  LayoutDashboard,
  Bus,
  Calendar,
  Image as ImageIcon,
  Users,
  Settings,
  CreditCard,
  Building2,
  Receipt,
  LogOut,
  Menu,
  ChevronLeft,
  ChevronRight,
  Shield,
  ArrowLeft,
  User,
  Zap,
  X,
  Paintbrush
} from 'lucide-vue-next'

const props = defineProps({
  portalType: {
    type: String,
    default: 'operator',
    validator: (v) => ['operator', 'admin'].includes(v)
  }
})

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const { containerClass } = useLayoutWidth()

// Collapsible sidebar state (Desktop: 256px expanded / 64px collapsed)
// Responsive default: <1280px defaults to collapsed (64px); >=1280px defaults to expanded (256px)
const isCollapsed = ref(typeof window !== 'undefined' ? window.innerWidth < 1280 : false)
// Mobile off-canvas sheet state
const isMobileOpen = ref(false)
// Theme Customizer modal/drawer state
const isThemeCustomizerOpen = ref(false)

const isAdmin = computed(() => props.portalType === 'admin')

const portalTitle = computed(() => {
  return isAdmin.value ? 'Platform Governance' : 'Partner Workspace'
})

const roleBadge = computed(() => {
  if (isAdmin.value) {
    const code = auth.customRole || 'ROLE_ADMIN'
    const isCustom = code !== 'ROLE_ADMIN'
    return {
      label: isCustom ? `${code} • ${auth.roleName}` : 'ROLE_ADMIN • Super Admin',
      class: isCustom
        ? 'bg-status-warning-bg text-status-warning border-transparent'
        : 'bg-background text-muted-foreground border-border'
    }
  }
  return { label: 'ROLE_OPERATOR', class: 'bg-background text-muted-foreground border-border' }
})

// Navigation Groups (Operator Portal)
const operatorNavGroups = [
  {
    title: 'Vận hành & Ký quỹ',
    items: [
      {
        label: 'Tổng quan & Ví Ký Quỹ',
        to: '/operator',
        exact: true,
        icon: CreditCard
      },
      {
        label: 'Đội xe & Tài xế',
        to: '/operator/fleet',
        exact: false,
        icon: Bus
      },
      {
        label: 'Lập lịch Chuyến xe',
        to: '/operator/trips',
        exact: false,
        icon: Calendar
      }
    ]
  },
  {
    title: 'Thương hiệu',
    items: [
      {
        label: 'Banner & Thương hiệu',
        to: '/operator/banners',
        exact: false,
        icon: ImageIcon
      }
    ]
  }
]

// Navigation Groups (Admin Platform Governance)
const adminNavGroups = [
  {
    title: 'Giám sát & Tài chính',
    items: [
      {
        label: 'Tổng quan & Đối soát',
        to: '/admin',
        exact: true,
        permissions: ['PAYMENT_REPORT_VIEW', 'PAYMENT_LIST_VIEW'],
        icon: LayoutDashboard
      },
      {
        label: 'Duyệt Rút tiền Escrow',
        to: '/admin/withdrawals',
        exact: false,
        permissions: ['WITHDRAWAL_VIEW'],
        icon: Receipt
      }
    ]
  },
  {
    title: 'Đối tác & Hệ thống',
    items: [
      {
        label: 'Duyệt Nhà xe & Hoa hồng',
        to: '/admin/operators',
        exact: false,
        permissions: ['OPERATOR_VIEW'],
        icon: Building2
      },
      {
        label: 'Kiểm duyệt Banner',
        to: '/admin/banners',
        exact: false,
        permissions: ['BANNER_VIEW'],
        icon: ImageIcon
      },
      {
        label: 'User, Role & Hoàn vé Admin',
        to: '/admin/users-bookings',
        exact: false,
        permissions: ['USER_VIEW', 'ROLE_MANAGE_CRUD', 'BOOKING_VIEW'],
        icon: Users
      },
      {
        label: 'Bến xe, Chuyến & Cấu hình',
        to: '/admin/settings',
        exact: false,
        permissions: ['STATION_VIEW', 'TRIP_MANAGE_CRUD', 'SYSTEM_SETTINGS_MANAGE'],
        icon: Settings
      }
    ]
  }
]

const navGroups = computed(() => {
  if (!isAdmin.value) return operatorNavGroups
  // FE-SEC-001: Fail-Closed sidebar menu when unauthenticated
  if (!auth.isAuthenticated) return []
  return adminNavGroups
    .map(group => ({
      title: group.title,
      items: group.items.filter(item => auth.hasAnyPermission(item.permissions))
    }))
    .filter(group => group.items.length > 0)
})

const menuItems = computed(() => {
  return navGroups.value.flatMap(group => group.items)
})

const currentRouteTitle = computed(() => {
  const all = menuItems.value
  const match = all.find(item => item.exact ? route.path === item.to : route.path.startsWith(item.to))
  return match?.label || 'Bảng điều khiển'
})

// B2-REV-01: Responsive sidebar default collapse handler
function handleResize() {
  if (typeof window !== 'undefined') {
    if (window.innerWidth >= 1024 && window.innerWidth < 1280) {
      isCollapsed.value = true
    } else if (window.innerWidth >= 1280) {
      isCollapsed.value = false
    }
  }
}

// FE-SEC-002: Tự động đồng bộ lại role & permissions từ GET /api/v1/auth/me khi khởi tạo/reload trang quản trị
onMounted(async () => {
  handleResize()
  if (typeof window !== 'undefined') {
    window.addEventListener('resize', handleResize)
  }
  if (isAdmin.value && auth.isAuthenticated) {
    const updated = await auth.refreshProfile()
    if (updated && !auth.isAdmin) {
      router.replace(auth.getHomeRoute())
    }
  }
})

onBeforeUnmount(() => {
  if (typeof window !== 'undefined') {
    window.removeEventListener('resize', handleResize)
  }
})

function isActive(item) {
  return route.path === item.to || (!item.exact && route.path.startsWith(item.to) && item.to !== '/operator' && item.to !== '/admin')
}

const userInitial = computed(() => (auth.user?.username || 'U')[0].toUpperCase())

function handleExitPreview() {
  auth.stopRolePreview()
  router.push('/admin/users-bookings')
}

function handleLogout() {
  auth.logout()
  router.push('/login')
}
</script>

<template>
  <div class="min-h-screen flex bg-sidebar text-foreground transition-colors duration-200">
    <!-- Desktop sidebar (256px expanded / 64px collapsed); hidden below lg, where the Sheet drawer is used -->
    <aside
      :class="[ 'bg-sidebar border-r border-sidebar-border flex flex-col transition-[width] duration-300 z-40 flex-shrink-0 select-none sticky top-0 h-screen', isCollapsed ? 'w-16' : 'w-64', 'hidden lg:flex' ]"
    >
      <div
        :class="[ 'h-16 flex items-center flex-shrink-0', isCollapsed ? 'justify-center px-0' : 'px-4 justify-between' ]"
      >
        <router-link
          to="/"
          :class="['flex items-center gap-2.5 overflow-hidden min-w-0', isCollapsed ? 'justify-center' : '']"
          :title="isCollapsed ? 'VeloBus' : undefined"
        >
          <BrandMark :size="30" />
          <div v-show="!isCollapsed" class="whitespace-nowrap min-w-0 leading-tight">
            <span class="block text-[15px] font-extrabold tracking-[-0.02em] text-foreground">VeloBus</span>
            <span class="block text-[12px] text-muted-foreground font-medium">{{ portalTitle }}</span>
          </div>
        </router-link>

        <button
          v-show="!isCollapsed"
          type="button"
          @click="isCollapsed = !isCollapsed"
          class="text-muted-foreground hover:text-foreground p-1.5 rounded-md hover:bg-background transition-colors flex-shrink-0"
          title="Thu gọn menu (64px)"
          aria-label="Thu gọn menu"
        >
          <ChevronLeft class="w-4 h-4" />
        </button>
      </div>

      <nav aria-label="Menu quản trị" :class="['flex-1 overflow-y-auto space-y-5 py-3', isCollapsed ? 'px-2.5' : 'px-3']">
        <div v-for="group in navGroups" :key="group.title" class="space-y-0.5">
          <div
            v-show="!isCollapsed"
            class="px-3 pb-1.5 text-[12px] font-semibold uppercase tracking-[0.08em] text-muted-foreground/80"
          >
            {{ group.title }}
          </div>

          <router-link
            v-for="item in group.items"
            :key="item.to"
            :to="item.to"
            :class="[ 'flex items-center gap-3 rounded-[10px] text-sm font-medium transition-colors duration-150', isCollapsed ? 'h-10 w-10 justify-center mx-auto' : 'h-10 px-3', isActive(item) ? 'sidebar-nav-active font-semibold' : 'text-sidebar-foreground hover:bg-background/70 hover:text-foreground' ]"
            :title="isCollapsed ? item.label : ''"
          >
            <component :is="item.icon" class="w-[18px] h-[18px] flex-shrink-0" />
            <span v-show="!isCollapsed" class="truncate">{{ item.label }}</span>
          </router-link>
        </div>
      </nav>

      <div class="p-3 space-y-2 flex-shrink-0">
        <div
          v-show="!isCollapsed"
          class="flex items-center gap-2.5 rounded-xl border border-sidebar-border bg-background p-2.5"
        >
          <span class="w-9 h-9 rounded-full bg-foreground text-background flex items-center justify-center font-bold text-[13px] flex-shrink-0">
            {{ userInitial }}
          </span>
          <div class="min-w-0">
            <p class="text-[13px] font-semibold text-foreground truncate">{{ auth.user?.username || 'VeloBus User' }}</p>
            <p class="text-[12px] text-muted-foreground truncate">{{ auth.roleName || (isAdmin ? 'Quản trị viên' : 'Nhà xe') }}</p>
          </div>
        </div>
        <router-link
          to="/"
          :class="[ 'flex items-center gap-2.5 h-9 text-[13px] text-muted-foreground hover:text-foreground transition-colors rounded-[10px] hover:bg-background/70', isCollapsed ? 'justify-center w-10 mx-auto' : 'px-3' ]"
          :title="isCollapsed ? 'Trang chủ đặt vé' : undefined"
        >
          <ArrowLeft class="w-4 h-4 flex-shrink-0" />
          <span v-show="!isCollapsed" class="whitespace-nowrap">Trang chủ đặt vé</span>
        </router-link>
      </div>
    </aside>

    <div class="flex-1 flex flex-col min-w-0">
      <!-- Role Preview Active Banner (PA-05) -->
      <div
        v-if="isAdmin && auth.previewRole"
        data-testid="role-preview-banner"
        class="bg-status-warning-bg text-status-warning px-4 sm:px-6 py-2.5 flex flex-wrap items-center justify-between gap-3 text-xs font-semibold z-40 border-b border-border"
      >
        <div class="flex flex-wrap items-center gap-2">
          <span class="px-2 py-0.5 rounded-full bg-background/70 text-[12px] font-bold uppercase tracking-wider flex items-center gap-1.5">
            <Zap class="w-3.5 h-3.5" />
            Chế Độ Xem Thử Role
          </span>
          <span>
            Giao diện & Sidebar đang giới hạn theo Role:
            <strong class="underline">{{ auth.previewRole.name }} ({{ auth.previewRole.code }})</strong>
            — {{ auth.previewRole.permissions?.length || 0 }}/26 quyền API được cấp
          </span>
        </div>
        <button
          type="button"
          data-testid="exit-role-preview-btn"
          @click="handleExitPreview"
          class="h-8 px-3 rounded-[10px] bg-foreground text-background hover:bg-foreground/90 text-xs font-bold transition-colors cursor-pointer flex items-center gap-1.5"
        >
          <X class="w-3.5 h-3.5" />
          <span>Thoát Xem Thử (Về Super Admin)</span>
        </button>
      </div>

      <header class="h-16 bg-sidebar/85 backdrop-blur-xl px-4 sm:px-6 lg:px-8 flex items-center justify-between gap-3 sticky top-0 z-30 flex-shrink-0 border-b border-sidebar-border">
        <div class="flex items-center gap-2 sm:gap-3 min-w-0">
          <button
            v-if="isCollapsed"
            type="button"
            @click="isCollapsed = false"
            class="hidden lg:flex text-muted-foreground hover:text-foreground rounded-[10px] hover:bg-background transition-colors h-9 w-9 items-center justify-center flex-shrink-0"
            title="Mở rộng menu (256px)"
            aria-label="Mở rộng menu"
          >
            <ChevronRight class="w-4 h-4" />
          </button>

          <Sheet v-model:open="isMobileOpen">
            <SheetTrigger as-child>
              <Button variant="ghost" size="sm" class="lg:hidden h-9 w-9 p-0 flex-shrink-0">
                <Menu class="h-5 w-5" />
                <span class="sr-only">Mở menu điều hướng</span>
              </Button>
            </SheetTrigger>
            <SheetContent side="left" class="w-72 p-0 flex flex-col bg-sidebar">
              <SheetHeader class="h-16 px-5 flex flex-row items-center text-left space-y-0">
                <div class="flex items-center gap-2.5">
                  <BrandMark :size="30" />
                  <div class="leading-tight">
                    <SheetTitle class="text-[15px] font-extrabold tracking-tight text-foreground">VeloBus</SheetTitle>
                    <p class="text-[12px] text-muted-foreground">{{ portalTitle }}</p>
                  </div>
                </div>
              </SheetHeader>
              <nav aria-label="Menu quản trị di động" class="px-3 py-2 space-y-5 flex-1 overflow-y-auto">
                <div v-for="group in navGroups" :key="group.title" class="space-y-0.5">
                  <p class="text-[12px] font-semibold uppercase tracking-[0.08em] text-muted-foreground/80 px-3 pb-1.5">
                    {{ group.title }}
                  </p>
                  <router-link
                    v-for="item in group.items"
                    :key="item.to"
                    :to="item.to"
                    @click="isMobileOpen = false"
                    :class="[ 'flex items-center gap-3 h-11 px-3 rounded-[10px] text-sm font-medium transition-colors', isActive(item) ? 'sidebar-nav-active font-semibold' : 'text-sidebar-foreground hover:bg-background/70 hover:text-foreground' ]"
                  >
                    <component :is="item.icon" class="w-[18px] h-[18px] flex-shrink-0" />
                    <span>{{ item.label }}</span>
                  </router-link>
                </div>
              </nav>
              <div class="p-3 border-t border-sidebar-border">
                <router-link
                  to="/"
                  @click="isMobileOpen = false"
                  class="flex items-center gap-2.5 h-10 px-3 text-sm text-muted-foreground hover:text-foreground rounded-[10px] hover:bg-background/70"
                >
                  <ArrowLeft class="w-4 h-4" />
                  <span>Quay về trang chủ đặt vé</span>
                </router-link>
              </div>
            </SheetContent>
          </Sheet>

          <router-link to="/" class="lg:hidden flex items-center" aria-label="VeloBus — Trang chủ">
            <BrandMark :size="28" />
          </router-link>

          <nav aria-label="Breadcrumb" class="hidden md:flex items-center gap-1.5 text-sm text-muted-foreground min-w-0">
            <span class="hidden xl:inline font-medium truncate max-w-[170px]">{{ portalTitle }}</span>
            <ChevronRight class="hidden xl:block w-3.5 h-3.5 text-muted-foreground/50 flex-shrink-0" />
            <span class="font-semibold text-foreground truncate max-w-[160px] xl:max-w-[240px]">{{ currentRouteTitle }}</span>
          </nav>

          <span
            class="hidden sm:inline-block text-[12px] px-2.5 py-1 rounded-full font-semibold border truncate max-w-[180px] md:max-w-[240px] flex-shrink-0 leading-none"
            :class="roleBadge.class"
            :title="roleBadge.label"
          >
            {{ roleBadge.label }}
          </span>
        </div>

        <div class="flex items-center gap-1.5 sm:gap-2 flex-shrink-0">
          <div class="hidden xl:block">
            <LayoutWidthSwitcher />
          </div>

          <NotificationCenter />

          <Button
            variant="ghost"
            size="sm"
            class="h-9 w-9 p-0 text-muted-foreground hover:text-foreground hover:bg-background"
            data-testid="theme-customizer-trigger"
            @click="isThemeCustomizerOpen = true"
            title="Tùy biến giao diện (Theme Customizer)"
          >
            <Paintbrush class="w-4 h-4" />
            <span class="sr-only">Tùy biến giao diện</span>
          </Button>

          <DropdownMenu>
            <DropdownMenuTrigger as-child>
              <Button variant="outline" size="sm" class="h-9 gap-2 pl-1 pr-2.5 rounded-full">
                <span class="w-7 h-7 rounded-full bg-foreground text-background flex items-center justify-center font-bold text-xs">
                  {{ userInitial }}
                </span>
                <span class="text-[13px] font-semibold text-foreground hidden sm:inline-block max-w-[120px] truncate">
                  {{ auth.user?.username || 'VeloBus User' }}
                </span>
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" class="w-60">
              <div class="px-2.5 py-2">
                <p class="text-sm font-semibold text-foreground">{{ auth.user?.username || 'VeloBus User' }}</p>
                <p class="text-xs text-muted-foreground truncate">{{ auth.roleName || auth.user?.email || 'user@velobus.vn' }}</p>
              </div>
              <DropdownMenuSeparator />
              <DropdownMenuItem as-child>
                <router-link :to="isAdmin ? '/profile' : '/operator/profile'">
                  <User class="w-4 h-4 text-muted-foreground" />
                  <span>{{ isAdmin ? 'Hồ sơ tài khoản' : 'Hồ sơ nhà xe' }}</span>
                </router-link>
              </DropdownMenuItem>
              <DropdownMenuItem as-child>
                <router-link to="/">
                  <Bus class="w-4 h-4 text-muted-foreground" />
                  <span>Trang đặt vé khách hàng</span>
                </router-link>
              </DropdownMenuItem>
              <DropdownMenuSeparator />
              <DropdownMenuItem class="text-destructive focus:bg-destructive/10 focus:text-destructive" @click="handleLogout">
                <LogOut class="w-4 h-4" />
                <span>Đăng xuất</span>
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      </header>

      <main class="flex-1 px-4 py-6 md:px-6 lg:px-8 lg:py-8 overflow-y-auto">
        <div :class="containerClass">
          <router-view />
        </div>
      </main>
    </div>

    <ThemeCustomizer v-model="isThemeCustomizerOpen" :show-floating-trigger="false" />
  </div>
</template>
