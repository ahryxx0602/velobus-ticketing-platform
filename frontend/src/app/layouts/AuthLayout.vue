<script setup>
import { ref } from 'vue'
import ThemeCustomizer from '@/shared/components/ThemeCustomizer.vue'
import BrandMark from '@/shared/components/BrandMark.vue'
import { Button } from '@/components/ui/button'
import { ShieldCheck, MapPin, Ticket, CalendarCheck, Paintbrush, ArrowLeft } from 'lucide-vue-next'

const isThemeCustomizerOpen = ref(false)

const pillars = [
  { icon: MapPin, text: 'Tra cứu tuyến xe trực tuyến' },
  { icon: Ticket, text: 'Vé điện tử QR xác thực' },
  { icon: CalendarCheck, text: 'Quản lý lịch trình và hoàn vé' },
  { icon: ShieldCheck, text: 'Thanh toán an toàn qua VNPay' }
]
</script>

<template>
  <div class="min-h-screen flex bg-background text-foreground transition-colors duration-200 relative">
    <!-- Brand panel (desktop) -->
    <div class="hidden lg:flex lg:w-[46%] relative overflow-hidden bg-[#101418] text-white flex-col justify-between p-12 select-none">
      <svg viewBox="0 0 600 600" class="absolute -right-24 top-10 w-[640px] opacity-60" aria-hidden="true">
        <path d="M0 520 C 160 520, 180 160, 330 170 S 520 420, 620 260" fill="none" stroke="#2C333C" stroke-width="2" />
        <path d="M0 520 C 160 520, 180 160, 330 170 S 520 420, 620 260" fill="none" stroke="#D63F18" stroke-width="2" stroke-dasharray="6 14" class="vb-dash" />
      </svg>

      <router-link to="/" class="relative flex items-center gap-3">
        <BrandMark :size="38" inverted />
        <div>
          <p class="text-lg font-extrabold tracking-tight">VeloBus</p>
          <p class="text-xs text-[#9AA1AB]">Nền tảng vé xe khách liên tỉnh</p>
        </div>
      </router-link>

      <div class="relative space-y-7 max-w-md">
        <div class="inline-flex items-center gap-2 rounded-full bg-white/[.06] border border-white/10 px-3 py-1.5 text-xs font-semibold text-[#FFB59E]">
          <span class="w-2 h-2 rounded-full bg-[#D63F18] vb-blink"></span>
          Đặt vé nhanh chóng & tiện lợi
        </div>

        <h2 class="text-4xl xl:text-[44px] font-extrabold leading-[1.08] tracking-[-0.035em]">
          Tìm chuyến, chọn ghế và quản lý vé của bạn ở một nơi.
        </h2>

        <p class="text-[15px] text-[#B6BCC5] leading-relaxed">
          Kết nối hành khách và nhà xe: tra cứu tuyến liên tỉnh, nhận vé điện tử, theo dõi hành trình và đối soát minh bạch.
        </p>

        <ul class="grid grid-cols-2 gap-x-4 gap-y-3 pt-1 text-sm text-[#D3D7DD]">
          <li v-for="p in pillars" :key="p.text" class="flex items-center gap-2.5">
            <span class="w-8 h-8 rounded-[10px] bg-white/[.06] border border-white/10 flex items-center justify-center flex-shrink-0">
              <component :is="p.icon" class="w-4 h-4 text-[#FF8A66]" />
            </span>
            <span>{{ p.text }}</span>
          </li>
        </ul>
      </div>

      <div class="relative text-xs text-[#9AA1AB] flex items-center justify-between border-t border-white/10 pt-6">
        <span>© 2026 VeloBus</span>
        <span class="flex items-center gap-1.5 font-medium">
          <ShieldCheck class="w-4 h-4 text-[#FF8A66]" />
          Thanh toán bảo mật
        </span>
      </div>
    </div>

    <!-- Form column -->
    <div class="flex-1 flex flex-col justify-center items-center p-6 sm:p-12 relative">
      <div class="absolute inset-0 vb-dots opacity-70 [mask-image:radial-gradient(ellipse_60%_50%_at_50%_40%,#000_10%,transparent_70%)] pointer-events-none" aria-hidden="true"></div>

      <div class="absolute top-4 right-4 sm:top-6 sm:right-6">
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
      </div>

      <div class="relative w-full max-w-[420px] vb-rise">
        <router-link to="/" class="lg:hidden flex items-center justify-center gap-2.5 mb-8">
          <BrandMark :size="34" />
          <span class="text-2xl font-extrabold tracking-tight text-foreground">VeloBus</span>
        </router-link>

        <router-view />

        <div class="mt-8 pt-6 border-t border-border text-center text-sm text-muted-foreground">
          <router-link to="/" class="inline-flex items-center gap-1.5 hover:text-foreground font-medium transition-colors">
            <ArrowLeft class="w-4 h-4" />
            Quay về Trang chủ tìm vé
          </router-link>
        </div>
      </div>
    </div>

    <ThemeCustomizer v-model="isThemeCustomizerOpen" :show-floating-trigger="false" />
  </div>
</template>
