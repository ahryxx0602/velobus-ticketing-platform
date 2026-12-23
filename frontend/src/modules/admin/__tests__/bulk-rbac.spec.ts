import { describe, it, expect, beforeEach, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore, ALL_ADMIN_PERMISSION_CODES } from '@/modules/auth/store'
import { adminApi } from '@/modules/admin/api'
import BulkActionBar from '@/shared/components/BulkActionBar.vue'
import BulkResultDialog from '@/shared/components/BulkResultDialog.vue'
import { DataTable } from '@/components/ui/table'
import AdminRolesView from '../views/AdminRolesView.vue'

function makeFakeJwt(payload: Record<string, any>): string {
  const encodeUtf8Base64Url = (obj: Record<string, any>) => {
    const utf8Str = encodeURIComponent(JSON.stringify(obj)).replace(/%([0-9A-F]{2})/g, (_, p1) =>
      String.fromCharCode(parseInt(p1, 16))
    )
    return btoa(utf8Str)
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/, '')
  }
  return `${encodeUtf8Base64Url({ alg: 'HS256', typ: 'JWT' })}.${encodeUtf8Base64Url(payload)}.sig`
}

const dialogStubs = {
  Dialog: { template: '<div v-if="$attrs.open"><slot /></div>' },
  DialogContent: { template: '<div data-testid="bulk-result-dialog"><slot /></div>' },
  DialogHeader: { template: '<div><slot /></div>' },
  DialogTitle: { template: '<div><slot /></div>' },
  DialogDescription: { template: '<div><slot /></div>' },
  DialogFooter: { template: '<div><slot /></div>' },
  AlertDialog: { template: '<div v-if="$attrs.open"><slot /></div>' },
  AlertDialogContent: { template: '<div><slot /></div>' },
  AlertDialogHeader: { template: '<div><slot /></div>' },
  AlertDialogTitle: { template: '<div><slot /></div>' },
  AlertDialogDescription: { template: '<div><slot /></div>' },
  AlertDialogFooter: { template: '<div><slot /></div>' },
  AlertDialogAction: { template: '<button @click="$emit(\'click\', $event)"><slot /></button>' },
  AlertDialogCancel: { template: '<button @click="$emit(\'click\', $event)"><slot /></button>' }
}

describe('Phase 1-3 Bulk Actions, Soft/Hard Delete & Super-Admin RBAC', () => {
  describe('BulkActionBar.vue', () => {
    it('does not render when selectedCount is 0', () => {
      const wrapper = mount(BulkActionBar, {
        props: { selectedCount: 0, itemLabel: 'bến xe' }
      })
      expect(wrapper.find('[data-testid="bulk-action-bar"]').exists()).toBe(false)
    })

    it('renders selected count, emits clear, and renders slot actions', async () => {
      const wrapper = mount(BulkActionBar, {
        props: { selectedCount: 3, itemLabel: 'bến xe' },
        slots: {
          default: '<button data-testid="slot-bulk-delete">Xóa hàng loạt</button>'
        }
      })

      const bar = wrapper.find('[data-testid="bulk-action-bar"]')
      expect(bar.exists()).toBe(true)
      expect(bar.text()).toContain('Đã chọn')
      expect(bar.text()).toContain('3')
      expect(bar.text()).toContain('bến xe')

      const slotBtn = wrapper.find('[data-testid="slot-bulk-delete"]')
      expect(slotBtn.exists()).toBe(true)
      expect(slotBtn.text()).toBe('Xóa hàng loạt')

      await wrapper.find('[data-testid="bulk-action-clear"]').trigger('click')
      expect(wrapper.emitted('clear')).toHaveLength(1)
    })
  })

  describe('BulkResultDialog.vue', () => {
    it('renders partial success counts (successCount, failureCount) and failedItems error reasons', () => {
      const wrapper = mount(BulkResultDialog, {
        props: {
          open: true,
          title: 'Kết quả xóa hàng loạt',
          result: {
            totalRequested: 3,
            successCount: 1,
            failureCount: 2,
            succeededIds: [10],
            failedItems: [
              { id: 11, reason: 'Đang có chuyến xe hoạt động' },
              { id: 12, reason: 'Không đủ quyền thực hiện thao tác' }
            ]
          }
        },
        global: {
          stubs: dialogStubs
        }
      })

      expect(wrapper.text()).toContain('Kết quả xóa hàng loạt')
      expect(wrapper.find('[data-testid="bulk-success-count"]').text()).toBe('1')
      expect(wrapper.find('[data-testid="bulk-failure-count"]').text()).toBe('2')

      const failedItems = wrapper.findAll('[data-testid="bulk-failed-item"]')
      expect(failedItems).toHaveLength(2)
      expect(failedItems[0].text()).toContain('ID #11')
      expect(failedItems[0].text()).toContain('Đang có chuyến xe hoạt động')
      expect(failedItems[1].text()).toContain('ID #12')
      expect(failedItems[1].text()).toContain('Không đủ quyền thực hiện thao tác')
    })
  })

  describe('DataTable.vue selection reset & emit behavior', () => {
    interface RowItem {
      id: number
      name: string
    }

    const columns: any[] = [
      {
        id: 'select',
        header: 'Chọn',
        cell: ({ row }: any) =>
          h('input', {
            type: 'checkbox',
            'data-testid': `row-checkbox-${row.original.id}`,
            checked: row.getIsSelected(),
            onChange: row.getToggleSelectedHandler()
          })
      },
      {
        accessorKey: 'name',
        header: 'Tên'
      }
    ]

    it('resets selection when data changes and emits update:selection once per change', async () => {
      const initialData: RowItem[] = [
        { id: 1, name: 'Bến xe Miền Đông' },
        { id: 2, name: 'Bến xe Miền Tây' }
      ]

      const wrapper = mount(DataTable, {
        props: {
          columns,
          data: initialData,
          pageSize: 10
        }
      })

      // Select row 1
      const cb1 = wrapper.find('[data-testid="row-checkbox-1"]')
      await cb1.setValue(true)
      await nextTick()

      let emitted = wrapper.emitted('update:selection') || []
      expect(emitted).toHaveLength(1)
      expect(emitted[0][0]).toEqual([{ id: 1, name: 'Bến xe Miền Đông' }])

      // Change data prop -> should reset selection and emit update:selection once with []
      await wrapper.setProps({
        data: [
          { id: 3, name: 'Bến xe Nước Ngầm' },
          { id: 4, name: 'Bến xe Giáp Bát' }
        ]
      })
      await nextTick()

      emitted = wrapper.emitted('update:selection') || []
      expect(emitted).toHaveLength(2)
      expect(emitted[1][0]).toEqual([])
    })
  })

  describe('AdminRolesView.vue Trash mode Super-Admin-Only Hard Delete RBAC guard', () => {
    const trashedRolesFixture = [
      {
        id: 101,
        code: 'CUSTOM_DELETED_OPS',
        name: 'Vận hành đã xóa',
        description: 'Role đã xóa mềm',
        permissions: ['STATION_MANAGE'],
        userCount: 0,
        systemRole: false
      }
    ]

    beforeEach(() => {
      if (typeof sessionStorage !== 'undefined' && typeof sessionStorage.clear === 'function') {
        sessionStorage.clear()
      }
      setActivePinia(createPinia())
      vi.restoreAllMocks()

      vi.spyOn(adminApi, 'getPermissionsCatalog').mockResolvedValue({
        data: { data: [] }
      } as any)
      vi.spyOn(adminApi, 'getRoles').mockResolvedValue({
        data: { data: [] }
      } as any)
      vi.spyOn(adminApi, 'getTrashedRoles').mockResolvedValue({
        data: { data: trashedRolesFixture }
      } as any)
    })

    it('shows Hard Delete button in Trash mode when isSuperAdmin === true', async () => {
      const auth = useAuthStore()
      auth.token = makeFakeJwt({
        sub: 'super-admin',
        role: 'ROLE_ADMIN',
        customRole: 'ROLE_ADMIN',
        roleName: 'Super Admin',
        exp: Math.floor(Date.now() / 1000) + 3600
      })

      expect(auth.isSuperAdmin).toBe(true)

      const wrapper = mount(AdminRolesView, {
        global: { stubs: dialogStubs }
      })
      await flushPromises()

      await wrapper.find('[data-testid="tab-trash"]').trigger('click')
      await flushPromises()

      expect(wrapper.find('[data-testid="trash-role-card-CUSTOM_DELETED_OPS"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="btn-restore-role-CUSTOM_DELETED_OPS"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="btn-hard-delete-role-CUSTOM_DELETED_OPS"]').exists()).toBe(true)

      // Also verify BulkActionBar Hard Delete button appears for Super Admin when a trashed role is selected
      await wrapper.find('[data-testid="select-trash-role-CUSTOM_DELETED_OPS"]').trigger('click')
      await nextTick()
      expect(wrapper.find('[data-testid="btn-bulk-hard-delete-roles"]').exists()).toBe(true)
    })

    it('hides Hard Delete button in Trash mode for Custom Admin (CUSTOM_ROLE_OPS with all catalog permissions)', async () => {
      const auth = useAuthStore()
      auth.token = makeFakeJwt({
        sub: 'custom-ops-admin',
        role: 'ROLE_ADMIN',
        customRole: 'CUSTOM_ROLE_OPS',
        roleName: 'Custom Ops Admin',
        permissions: [...ALL_ADMIN_PERMISSION_CODES],
        exp: Math.floor(Date.now() / 1000) + 3600
      })

      expect(auth.isSuperAdmin).toBe(false)
      expect(auth.customRole).toBe('CUSTOM_ROLE_OPS')
      expect(auth.hasPermission('ROLE_MANAGE_CRUD')).toBe(true)

      const wrapper = mount(AdminRolesView, {
        global: { stubs: dialogStubs }
      })
      await flushPromises()

      await wrapper.find('[data-testid="tab-trash"]').trigger('click')
      await flushPromises()

      expect(wrapper.find('[data-testid="trash-role-card-CUSTOM_DELETED_OPS"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="btn-restore-role-CUSTOM_DELETED_OPS"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="btn-hard-delete-role-CUSTOM_DELETED_OPS"]').exists()).toBe(false)

      // Also verify BulkActionBar hides Hard Delete for Custom Admin even when selected
      await wrapper.find('[data-testid="select-trash-role-CUSTOM_DELETED_OPS"]').trigger('click')
      await nextTick()
      expect(wrapper.find('[data-testid="btn-bulk-hard-delete-roles"]').exists()).toBe(false)
    })
  })
})
