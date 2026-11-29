import plugin from 'tailwindcss/plugin'

/**
 * Minimal enter/exit animation utilities (API-compatible subset of tailwindcss-animate):
 * animate-in / animate-out, fade-in-*, fade-out-*, zoom-in-*, zoom-out-*, slide-in-from-*, slide-out-to-*.
 */
const animatePlugin = plugin(({ addUtilities, matchUtilities, theme }) => {
  addUtilities({
    '@keyframes enter': {
      from: {
        opacity: 'var(--tw-enter-opacity, 1)',
        transform: 'translate3d(var(--tw-enter-translate-x, 0), var(--tw-enter-translate-y, 0), 0) scale3d(var(--tw-enter-scale, 1), var(--tw-enter-scale, 1), var(--tw-enter-scale, 1))',
      },
    },
    '@keyframes exit': {
      to: {
        opacity: 'var(--tw-exit-opacity, 1)',
        transform: 'translate3d(var(--tw-exit-translate-x, 0), var(--tw-exit-translate-y, 0), 0) scale3d(var(--tw-exit-scale, 1), var(--tw-exit-scale, 1), var(--tw-exit-scale, 1))',
      },
    },
    '.animate-in': {
      animationName: 'enter',
      animationDuration: '180ms',
      animationTimingFunction: 'cubic-bezier(.2,.7,.2,1)',
      '--tw-enter-opacity': 'initial',
      '--tw-enter-scale': 'initial',
      '--tw-enter-translate-x': 'initial',
      '--tw-enter-translate-y': 'initial',
    },
    '.animate-out': {
      animationName: 'exit',
      animationDuration: '140ms',
      animationTimingFunction: 'ease-in',
      animationFillMode: 'forwards',
      '--tw-exit-opacity': 'initial',
      '--tw-exit-scale': 'initial',
      '--tw-exit-translate-x': 'initial',
      '--tw-exit-translate-y': 'initial',
    },
  })
  const opacity = { 0: '0', 50: '0.5', 100: '1' }
  const scale = { 0: '0', 90: '.9', 95: '.95', 100: '1' }
  const translate = { ...theme('translate'), full: '100%' }
  matchUtilities({ 'fade-in': (v) => ({ '--tw-enter-opacity': v }), 'fade-out': (v) => ({ '--tw-exit-opacity': v }) }, { values: opacity })
  matchUtilities({ 'zoom-in': (v) => ({ '--tw-enter-scale': v }), 'zoom-out': (v) => ({ '--tw-exit-scale': v }) }, { values: scale })
  matchUtilities({
    'slide-in-from-top': (v) => ({ '--tw-enter-translate-y': `-${v}` }),
    'slide-in-from-bottom': (v) => ({ '--tw-enter-translate-y': v }),
    'slide-in-from-left': (v) => ({ '--tw-enter-translate-x': `-${v}` }),
    'slide-in-from-right': (v) => ({ '--tw-enter-translate-x': v }),
    'slide-out-to-top': (v) => ({ '--tw-exit-translate-y': `-${v}` }),
    'slide-out-to-bottom': (v) => ({ '--tw-exit-translate-y': v }),
    'slide-out-to-left': (v) => ({ '--tw-exit-translate-x': `-${v}` }),
    'slide-out-to-right': (v) => ({ '--tw-exit-translate-x': v }),
  }, { values: translate })
  matchUtilities({ duration: (v) => ({ animationDuration: v }) }, { values: theme('transitionDuration') })
})

/** Wrap a CSS variable so Tailwind opacity modifiers (bg-primary/10) work. */
const v = (name: string) => `color-mix(in srgb, var(${name}) calc(<alpha-value> * 100%), transparent)`

/** @type {import('tailwindcss').Config} */
export default {
  darkMode: ['selector', ':where(.dark, .app-dark)'],
  content: [
    './index.html',
    './src/**/*.{vue,js,ts,jsx,tsx}',
  ],
  theme: {
    extend: {
      fontSize: {
        // Slightly larger small sizes: the UI leans heavily on text-xs / text-[11px]
        xs: ['0.8125rem', { lineHeight: '1.25rem' }],
        sm: ['0.875rem', { lineHeight: '1.375rem' }],
      },
      fontFamily: {
        sans: ['Be Vietnam Pro', 'Inter', 'system-ui', '-apple-system', 'sans-serif'],
        mono: ['JetBrains Mono', 'ui-monospace', 'SFMono-Regular', 'Menlo', 'Monaco', 'Consolas', 'monospace'],
      },
      colors: {
        // Shadcn & Claude+ Semantic CSS Variables
        border: v('--border'),
        input: v('--input'),
        ring: v('--ring'),
        background: v('--background'),
        foreground: v('--foreground'),
        primary: {
          DEFAULT: v('--primary'),
          foreground: v('--primary-foreground'),
          effective: v('--primary-effective'),
        },
        secondary: {
          DEFAULT: v('--secondary'),
          foreground: v('--secondary-foreground'),
        },
        destructive: {
          DEFAULT: v('--destructive'),
          foreground: v('--destructive-foreground'),
          effective: v('--destructive-effective'),
        },
        muted: {
          DEFAULT: v('--muted'),
          foreground: v('--muted-foreground'),
        },
        accent: {
          DEFAULT: v('--accent'),
          foreground: v('--accent-foreground'),
        },
        popover: {
          DEFAULT: v('--popover'),
          foreground: v('--popover-foreground'),
        },
        card: {
          DEFAULT: v('--card'),
          foreground: v('--card-foreground'),
        },
        sidebar: {
          DEFAULT: v('--sidebar'),
          foreground: v('--sidebar-foreground'),
          primary: v('--sidebar-primary'),
          'primary-foreground': v('--sidebar-primary-foreground'),
          accent: v('--sidebar-accent'),
          'accent-foreground': v('--sidebar-accent-foreground'),
          border: v('--sidebar-border'),
          ring: v('--sidebar-ring'),
        },
        status: {
          success: v('--status-success'),
          'success-bg': v('--status-success-bg'),
          warning: v('--status-warning'),
          'warning-bg': v('--status-warning-bg'),
          danger: v('--status-danger'),
          'danger-bg': v('--status-danger-bg'),
          info: v('--status-info'),
          'info-bg': v('--status-info-bg'),
        },

        // Legacy VeloBus tokens (Retained for existing production views)
        'brand-navy': v('--brand-navy'),
        'brand-navy-hover': v('--brand-navy-hover'),
        'primary-600': v('--primary-600'),
        'primary-700': v('--primary-700'),
        'primary-100': v('--primary-100'),
        'accent-500': v('--accent-500'),
        'canvas': v('--canvas'),
        'surface': v('--surface'),
        'surface-muted': v('--surface-muted'),
        'border-default': v('--border-default'),
        'border-strong': v('--border-strong'),
        'text-primary': v('--text-primary'),
        'text-secondary': v('--text-secondary'),
        'text-muted': v('--text-muted'),
      },
      borderRadius: {
        DEFAULT: v('--radius'),
        sm: 'var(--radius-checkbox, 4px)',
        md: 'var(--radius-control, 8px)',
        lg: 'calc(var(--radius) - 4px)',
        xl: 'var(--radius-surface, 16px)',
        hero: '20px',
        // Semantic role-specific geometry tokens (REV-01)
        checkbox: 'var(--radius-checkbox, 4px)',
        calendar: 'var(--radius-calendar, 6px)',
        control: 'var(--radius-control, 8px)',
        badge: 'var(--radius-badge, 6px)',
        surface: 'var(--radius-surface, 16px)',
        pill: 'var(--radius-pill, 9999px)',
      },
      boxShadow: {
        xs: '0 1px 2px rgba(16, 20, 24, .05)',
        card: '0 1px 2px rgba(16, 20, 24, .04)',
        lifted: '0 24px 48px -24px rgba(16, 20, 24, .25)',
        glow: '0 8px 24px -8px rgba(214, 63, 24, .5)',
        dropdown: '0 12px 32px -8px rgba(16, 20, 24, .16)',
        dialog: '0 30px 80px -20px rgba(16, 20, 24, .35)',
      },
    },
  },
  plugins: [animatePlugin],
}
