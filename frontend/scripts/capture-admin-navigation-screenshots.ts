import { chromium } from '@playwright/test'
import path from 'path'
import fs from 'fs'
import { fileURLToPath } from 'url'
import { spawn, ChildProcess } from 'child_process'
import http from 'http'

const __filename = fileURLToPath(import.meta.url)
const __dirname = path.dirname(__filename)
const TARGET_DIR = path.resolve(__dirname, '../../docs/frontend-v2/screenshots-admin-navigation-refactor')

if (!fs.existsSync(TARGET_DIR)) {
  fs.mkdirSync(TARGET_DIR, { recursive: true })
}

const BASE_URL = 'http://127.0.0.1:4173'

function makeE2eJwt(role = 'ROLE_ADMIN', username = 'admin') {
  const header = Buffer.from(JSON.stringify({ alg: 'HS256', typ: 'JWT' }))
    .toString('base64')
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '')
  const payload = Buffer.from(
    JSON.stringify({
      sub: username,
      role: role,
      exp: Math.floor(Date.now() / 1000) + 86400,
    })
  )
    .toString('base64')
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '')
  return `${header}.${payload}.mock_e2e_signature`
}

function checkServer(): Promise<boolean> {
  return new Promise((resolve) => {
    const req = http.get(BASE_URL, (res) => {
      resolve(res.statusCode !== undefined && res.statusCode < 500)
    })
    req.on('error', () => resolve(false))
    req.setTimeout(1000, () => {
      req.destroy()
      resolve(false)
    })
  })
}

async function ensureServer(): Promise<ChildProcess | null> {
  const isRunning = await checkServer()
  if (isRunning) {
    console.log(`Server already running at ${BASE_URL}`)
    return null
  }

  console.log(`Starting vite preview on port 4173...`)
  const frontendDir = path.resolve(__dirname, '..')
  const server = spawn('npm', ['run', 'preview', '--', '--port', '4173'], {
    cwd: frontendDir,
    stdio: 'pipe',
    shell: true
  })

  // Wait for server to become responsive
  let attempts = 0
  while (attempts < 30) {
    await new Promise((r) => setTimeout(r, 1000))
    if (await checkServer()) {
      console.log(`Vite preview server is now ready at ${BASE_URL}`)
      return server
    }
    attempts++
  }

  throw new Error('Vite preview server failed to start within 30 seconds')
}

async function setupSyntheticMocks(page: any) {
  // 1. Mock auth/me (Super Admin with all 26 permissions)
  await page.route('**/api/v1/auth/me', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        success: true,
        data: {
          id: 1,
          username: 'admin',
          role: 'ROLE_ADMIN',
          customRole: 'ROLE_ADMIN',
          roleName: 'Quản trị viên tối cao',
          permissions: [
            'PAYMENT_REPORT_VIEW', 'PAYMENT_LIST_VIEW', 'PAYMENT_RECONCILE_RESOLVE',
            'OPERATOR_VIEW', 'OPERATOR_CREATE_UPDATE', 'OPERATOR_APPROVE_REJECT', 'OPERATOR_SUSPEND', 'OPERATOR_COMMISSION_MANAGE',
            'WITHDRAWAL_VIEW', 'WITHDRAWAL_APPROVE', 'WITHDRAWAL_REJECT',
            'BANNER_VIEW', 'BANNER_CREATE_DELETE', 'BANNER_APPROVE_REJECT',
            'USER_VIEW', 'USER_CREATE_UPDATE_DELETE', 'USER_STATUS_LOCK', 'USER_PASSWORD_RESET', 'USER_ROLE_ASSIGN', 'ROLE_MANAGE_CRUD',
            'BOOKING_VIEW', 'BOOKING_FORCE_REFUND',
            'STATION_VIEW', 'STATION_CREATE_UPDATE_DELETE', 'TRIP_MANAGE_CRUD', 'SYSTEM_SETTINGS_MANAGE'
          ]
        }
      })
    })
  })

  // 2. Mock payment reports (Dashboard)
  await page.route('**/api/v1/admin/payments/reports*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: {
          grossRevenue: 850000000,
          netRevenue: 85000000,
          successCount: 1420,
          failedCount: 15,
          pendingCount: 22,
          refundCount: 8,
          reconciliationCount: 5,
          commissionRate: 10
        }
      })
    })
  })

  // 3. Mock payments list (Reconciliation)
  await page.route('**/api/v1/admin/payments*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: {
          items: [
            {
              id: 1,
              txnRef: 'VNP_20261128_001',
              bookingCode: 'VB-BK-001',
              amount: 384000,
              vnpayStatus: '00',
              internalStatus: 'CONFIRMED',
              discrepancyType: 'NONE',
              createdAt: '2026-11-28T10:00:00'
            },
            {
              id: 2,
              txnRef: 'VNP_20261128_002',
              bookingCode: 'VB-BK-002',
              amount: 450000,
              vnpayStatus: '00',
              internalStatus: 'PENDING_PAYMENT',
              discrepancyType: 'STATUS_MISMATCH',
              createdAt: '2026-11-28T11:15:00'
            }
          ],
          totalElements: 2,
          totalPages: 1,
          page: 0,
          size: 10
        }
      })
    })
  })

  // 4. Mock withdrawals
  await page.route('**/api/v1/admin/partners/withdrawals*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: [
          {
            id: 'WDR-20261128-001',
            operatorId: 10,
            operatorName: 'Phương Trang FUTA Bus Lines',
            bankName: 'Vietcombank',
            accountNumber: '0071001234567',
            accountHolderName: 'CONG TY CP XE KHACH PHUONG TRANG',
            amount: 50000000,
            status: 'PENDING',
            createdAt: '2026-11-28 09:30:00'
          },
          {
            id: 'WDR-20261128-002',
            operatorId: 11,
            operatorName: 'Thành Bưởi Limousine',
            bankName: 'Techcombank',
            accountNumber: '1903456789001',
            accountHolderName: 'CONG TY TNHH THANH BUOI',
            amount: 35000000,
            status: 'PENDING',
            createdAt: '2026-11-28 10:15:00'
          },
          {
            id: 'WDR-20261127-010',
            operatorId: 12,
            operatorName: 'Hoàng Long Asia Bus',
            bankName: 'BIDV',
            accountNumber: '1241000123456',
            accountHolderName: 'CONG TY CP HOANG LONG',
            amount: 25000000,
            status: 'APPROVED',
            createdAt: '2026-11-27 15:45:00'
          }
        ]
      })
    })
  })

  // 5. Mock operators
  await page.route('**/api/v1/admin/partners/operators*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: [
          {
            id: 10,
            name: 'Phương Trang FUTA Bus Lines',
            contactEmail: 'hotro@futa.vn',
            contactPhone: '19006067',
            status: 'ACTIVE',
            commissionRate: 10,
            totalVehicles: 45,
            totalDrivers: 60,
            createdAt: '2026-01-15T08:00:00'
          },
          {
            id: 11,
            name: 'Thành Bưởi Limousine',
            contactEmail: 'thanhbuoi@limo.vn',
            contactPhone: '19001900',
            status: 'PENDING_APPROVAL',
            commissionRate: 12,
            totalVehicles: 28,
            totalDrivers: 35,
            createdAt: '2026-10-01T09:00:00'
          }
        ]
      })
    })
  })

  // 6. Mock global commission
  await page.route('**/api/v1/admin/partners/commission/global*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: {
          defaultCommissionRate: 10
        }
      })
    })
  })

  // 7. Mock banners
  await page.route('**/api/v1/admin/partners/banners*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: [
          {
            id: 1,
            title: 'Ưu đãi Giáng sinh 2026',
            imageUrl: 'https://images.unsplash.com/photo-1544620347-c4fd4a3d5957?w=1200&h=400&fit=crop',
            position: 'HOME_HERO',
            status: 'ACTIVE',
            linkUrl: '/search?promo=xmas2026',
            startDate: '2026-12-01',
            endDate: '2026-12-31'
          },
          {
            id: 2,
            title: 'Tuyến mới Sài Gòn - Đà Lạt',
            imageUrl: 'https://images.unsplash.com/photo-1570125909232-eb263c188f7e?w=1200&h=400&fit=crop',
            position: 'SEARCH_SIDEBAR',
            status: 'ACTIVE',
            linkUrl: '/trips/1/seats',
            startDate: '2026-11-20',
            endDate: '2026-12-20'
          }
        ]
      })
    })
  })

  // 8. Mock users
  await page.route('**/api/v1/admin/users*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: {
          items: [
            {
              id: 1,
              username: 'admin',
              email: 'admin@velobus.vn',
              fullName: 'Hệ Thống Quản Trị',
              role: 'ROLE_ADMIN',
              status: 'ACTIVE',
              createdAt: '2026-01-01T00:00:00'
            },
            {
              id: 2,
              username: 'operator_futa',
              email: 'futa@partners.velobus.vn',
              fullName: 'Điều Hành Phương Trang',
              role: 'ROLE_OPERATOR',
              status: 'ACTIVE',
              createdAt: '2026-01-15T08:00:00'
            },
            {
              id: 3,
              username: 'customer_thanh',
              email: 'thanh.nguyen@example.com',
              fullName: 'Nguyễn Văn Thành',
              role: 'ROLE_CUSTOMER',
              status: 'ACTIVE',
              createdAt: '2026-05-10T14:30:00'
            }
          ],
          totalElements: 3,
          totalPages: 1,
          page: 0,
          size: 10
        }
      })
    })
  })

  // 9. Mock roles and permissions catalog
  await page.route('**/api/v1/admin/roles/permissions-catalog*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: [
          {
            moduleCode: 'MOD_DASHBOARD',
            moduleName: '1. Tổng quan & Đối soát',
            routePath: '/admin',
            viewPermissionCode: 'PAYMENT_REPORT_VIEW',
            permissions: [
              { code: 'PAYMENT_REPORT_VIEW', name: 'Xem báo cáo KPI doanh thu', httpMethod: 'GET', apiPattern: '/api/v1/admin/payments/reports', description: 'Xem 4 thẻ KPI GMV, hoa hồng, tổng đơn vé và nhà xe', viewPermission: true },
              { code: 'PAYMENT_LIST_VIEW', name: 'Xem danh sách giao dịch & đối soát', httpMethod: 'GET', apiPattern: '/api/v1/admin/payments', description: 'Xem bảng lịch sử giao dịch và cảnh báo lệch số dư VNPay', viewPermission: true },
              { code: 'PAYMENT_RECONCILE_RESOLVE', name: 'Xử lý cảnh báo đối soát', httpMethod: 'POST', apiPattern: '/api/v1/admin/payments/*/reconcile', description: 'Xác nhận đã xử lý cảnh báo lệch đối soát VNPay ↔ Escrow', viewPermission: false }
            ]
          },
          {
            moduleCode: 'MOD_OPERATORS',
            moduleName: '2. Nhà xe & Hoa hồng',
            routePath: '/admin/operators',
            viewPermissionCode: 'OPERATOR_VIEW',
            permissions: [
              { code: 'OPERATOR_VIEW', name: 'Xem danh sách đối tác nhà xe', httpMethod: 'GET', apiPattern: '/api/v1/admin/partners/operators*', description: 'Hiển thị menu Nhà xe & xem danh sách hồ sơ đối tác vận tải', viewPermission: true },
              { code: 'OPERATOR_CREATE_UPDATE', name: 'Thêm / Sửa / Xóa hồ sơ nhà xe', httpMethod: 'POST|PUT|DELETE', apiPattern: '/api/v1/admin/partners/operators*', description: 'Tạo mới, cập nhật thông tin hoặc xóa hồ sơ đối tác nhà xe', viewPermission: false },
              { code: 'OPERATOR_APPROVE_REJECT', name: 'Phê duyệt / Từ chối nhà xe', httpMethod: 'PUT', apiPattern: '/api/v1/admin/partners/operators/*/approve|reject', description: 'Thẩm định duyệt hoặc từ chối hồ sơ đăng ký nhà xe mới', viewPermission: false },
              { code: 'OPERATOR_SUSPEND', name: 'Đình chỉ / Mở khóa nhà xe', httpMethod: 'PUT', apiPattern: '/api/v1/admin/partners/operators/*/suspend', description: 'Tạm đình chỉ hoặc kích hoạt lại hoạt động của nhà xe', viewPermission: false },
              { code: 'OPERATOR_COMMISSION_MANAGE', name: 'Cấu hình hoa hồng 2 cấp', httpMethod: 'PUT', apiPattern: '/api/v1/admin/partners/operators/*/commission', description: 'Thiết lập tỷ lệ chiết khấu hoa hồng riêng cho từng nhà xe', viewPermission: false }
            ]
          },
          {
            moduleCode: 'MOD_WITHDRAWALS',
            moduleName: '3. Giải ngân Ví Escrow',
            routePath: '/admin/withdrawals',
            viewPermissionCode: 'WITHDRAWAL_VIEW',
            permissions: [
              { code: 'WITHDRAWAL_VIEW', name: 'Xem danh sách lệnh rút tiền', httpMethod: 'GET', apiPattern: '/api/v1/admin/partners/withdrawals*', description: 'Hiển thị menu Giải ngân & xem các yêu cầu rút tiền ví ký quỹ', viewPermission: true },
              { code: 'WITHDRAWAL_APPROVE', name: 'Phê duyệt giải ngân', httpMethod: 'PUT', apiPattern: '/api/v1/admin/partners/withdrawals/*/approve', description: 'Duyệt chi chuyển khoản và khấu trừ số dư Locked Balance', viewPermission: false },
              { code: 'WITHDRAWAL_REJECT', name: 'Từ chối lệnh rút tiền', httpMethod: 'PUT', apiPattern: '/api/v1/admin/partners/withdrawals/*/reject', description: 'Từ chối lệnh rút và hoàn trả số dư về ví khả dụng của nhà xe', viewPermission: false }
            ]
          },
          {
            moduleCode: 'MOD_BANNERS',
            moduleName: '4. Banner & Truyền thông',
            routePath: '/admin/banners',
            viewPermissionCode: 'BANNER_VIEW',
            permissions: [
              { code: 'BANNER_VIEW', name: 'Xem danh sách banner quảng cáo', httpMethod: 'GET', apiPattern: '/api/v1/admin/partners/banners*', description: 'Hiển thị menu Banner & xem danh sách các chiến dịch quảng cáo', viewPermission: true },
              { code: 'BANNER_CREATE_DELETE', name: 'Tạo / Sửa / Xóa banner toàn sàn', httpMethod: 'POST|PUT|DELETE', apiPattern: '/api/v1/admin/partners/banners*', description: 'Quản trị banner quảng bá chương trình của sàn', viewPermission: false },
              { code: 'BANNER_APPROVE_REJECT', name: 'Kiểm duyệt banner nhà xe', httpMethod: 'PUT', apiPattern: '/api/v1/admin/partners/banners/*/approve|reject', description: 'Kiểm duyệt nội dung banner do các nhà xe đối tác gửi lên', viewPermission: false }
            ]
          },
          {
            moduleCode: 'MOD_IAM',
            moduleName: '5. Người dùng & Phân quyền RBAC',
            routePath: '/admin/users',
            viewPermissionCode: 'USER_VIEW',
            permissions: [
              { code: 'USER_VIEW', name: 'Xem danh sách người dùng', httpMethod: 'GET', apiPattern: '/api/v1/admin/users*', description: 'Hiển thị menu Người dùng & tra cứu tài khoản toàn hệ thống', viewPermission: true },
              { code: 'USER_CREATE_UPDATE_DELETE', name: 'Thêm / Sửa / Xóa người dùng', httpMethod: 'POST|PUT|DELETE', apiPattern: '/api/v1/admin/users*', description: 'Quản trị danh tính tài khoản nhân sự và khách hàng', viewPermission: false },
              { code: 'USER_STATUS_LOCK', name: 'Khóa / Mở khóa tài khoản', httpMethod: 'PATCH', apiPattern: '/api/v1/admin/users/*/status', description: 'Đình chỉ hoặc khôi phục quyền truy cập của tài khoản', viewPermission: false },
              { code: 'USER_PASSWORD_RESET', name: 'Đặt lại mật khẩu tài khoản', httpMethod: 'POST', apiPattern: '/api/v1/admin/users/*/reset-password', description: 'Khôi phục mật khẩu truy cập cho nhân viên hoặc khách hàng', viewPermission: false },
              { code: 'USER_ROLE_ASSIGN', name: 'Gán vai trò nghiệp vụ (RBAC)', httpMethod: 'PATCH', apiPattern: '/api/v1/admin/users/*/role', description: 'Gán Custom Role phân quyền theo vị trí công việc cho nhân sự', viewPermission: false },
              { code: 'ROLE_MANAGE_CRUD', name: 'Quản lý Role & 7x26 Quyền API', httpMethod: 'GET|POST|PUT|DELETE', apiPattern: '/api/v1/admin/roles*', description: 'Thiết lập danh mục Role động và ma trận 26 quyền API nghiệp vụ', viewPermission: false }
            ]
          },
          {
            moduleCode: 'MOD_BOOKINGS',
            moduleName: '6. Đơn vé & Hoàn tiền Admin',
            routePath: '/admin/bookings',
            viewPermissionCode: 'BOOKING_VIEW',
            permissions: [
              { code: 'BOOKING_VIEW', name: 'Tra cứu đơn đặt vé toàn sàn', httpMethod: 'GET', apiPattern: '/api/v1/admin/bookings*', description: 'Hiển thị menu Đơn vé & tra cứu chi tiết thông tin vé khách hàng', viewPermission: true },
              { code: 'BOOKING_FORCE_REFUND', name: 'Cưỡng chế hoàn tiền vé (Admin)', httpMethod: 'POST', apiPattern: '/api/v1/admin/bookings/*/refund', description: 'Cưỡng chế hủy vé và hoàn tiền về ví/tài khoản khách hàng khi có tranh chấp', viewPermission: false }
            ]
          },
          {
            moduleCode: 'MOD_SETTINGS',
            moduleName: '7. Bến xe, Chuyến xe & Cấu hình',
            routePath: '/admin/settings',
            viewPermissionCode: 'SYSTEM_SETTINGS_MANAGE',
            permissions: [
              { code: 'STATION_VIEW', name: 'Xem danh mục bến xe liên tỉnh', httpMethod: 'GET', apiPattern: '/api/v1/admin/stations*', description: 'Hiển thị menu Bến xe & tra cứu danh mục bến xe vận tải', viewPermission: true },
              { code: 'STATION_CREATE_UPDATE_DELETE', name: 'Thêm / Sửa / Xóa bến xe', httpMethod: 'POST|PUT|DELETE', apiPattern: '/api/v1/admin/stations*', description: 'Quản trị tọa độ, thông tin liên hệ và danh mục bến xe toàn quốc', viewPermission: false },
              { code: 'TRIP_MANAGE_CRUD', name: 'Quản trị lịch trình chuyến xe toàn sàn', httpMethod: 'GET|POST|PUT|PATCH|DELETE', apiPattern: '/api/v1/admin/trips*', description: 'Hiển thị menu Chuyến xe, kiểm duyệt hoặc điều chỉnh lịch trình chuyến', viewPermission: true },
              { code: 'SYSTEM_SETTINGS_MANAGE', name: 'Cấu hình tham số vận hành toàn sàn', httpMethod: 'GET|PUT', apiPattern: '/api/v1/admin/settings*', description: 'Thiết lập tỷ lệ hoa hồng mặc định, timeout giữ chỗ và tham số hệ thống', viewPermission: false }
            ]
          }
        ]
      })
    })
  })

  await page.route('**/api/v1/admin/roles*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: [
          {
            id: 1,
            code: 'ROLE_FINANCE_OFFICER',
            name: 'Chuyên viên Đối soát & Tài chính',
            description: 'Quản lý doanh thu, xem giao dịch và đối soát VNPay',
            permissions: ['PAYMENT_REPORT_VIEW', 'PAYMENT_LIST_VIEW', 'PAYMENT_RECONCILE_RESOLVE', 'WITHDRAWAL_VIEW']
          },
          {
            id: 2,
            code: 'ROLE_OPS_COORDINATOR',
            name: 'Điều phối viên Vận hành',
            description: 'Quản lý lịch trình, bến xe và đơn đặt vé',
            permissions: ['BOOKING_VIEW', 'BOOKING_FORCE_REFUND', 'STATION_VIEW', 'TRIP_MANAGE_CRUD', 'OPERATOR_VIEW']
          }
        ]
      })
    })
  })

  // 10. Mock bookings
  await page.route('**/api/v1/admin/bookings*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: {
          items: [
            {
              id: 1,
              bookingReference: 'VB-BK-20261128-001',
              customerName: 'Nguyễn Văn Thành',
              customerPhone: '0901234567',
              tripCode: 'SG-DL-0800',
              seatCount: 1,
              seats: ['A01'],
              totalAmount: 384000,
              status: 'CONFIRMED',
              paymentStatus: 'PAID',
              createdAt: '2026-11-28T08:15:00'
            },
            {
              id: 2,
              bookingReference: 'VB-BK-20261128-002',
              customerName: 'Trần Thị Mai',
              customerPhone: '0912345678',
              tripCode: 'SG-DL-1030',
              seatCount: 2,
              seats: ['B01', 'B02'],
              totalAmount: 900000,
              status: 'CONFIRMED',
              paymentStatus: 'PAID',
              createdAt: '2026-11-28T09:45:00'
            }
          ],
          totalElements: 2,
          totalPages: 1,
          page: 0,
          size: 10
        }
      })
    })
  })

  // 11. Mock stations
  await page.route('**/api/v1/admin/stations*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: [
          {
            id: 1,
            code: 'BX-MD',
            name: 'Bến xe Miền Đông Mới',
            city: 'TP. Hồ Chí Minh',
            address: '501 Hoàng Hữu Nam, Long Bình, TP. Thủ Đức',
            status: 'ACTIVE'
          },
          {
            id: 2,
            code: 'BX-DL',
            name: 'Bến xe Liên Tỉnh Đà Lạt',
            city: 'Lâm Đồng',
            address: '01 Tô Hiến Thành, Phường 3, TP. Đà Lạt',
            status: 'ACTIVE'
          },
          {
            id: 3,
            code: 'BX-DN',
            name: 'Bến xe Trung Tâm Đà Nẵng',
            city: 'Đà Nẵng',
            address: 'Tôn Đức Thắng, Hòa Minh, Liên Chiểu',
            status: 'ACTIVE'
          }
        ]
      })
    })
  })

  // 12. Mock trips
  await page.route('**/api/v1/admin/trips*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: [
          {
            id: 1,
            tripCode: 'SG-DL-0800',
            operatorName: 'Phương Trang FUTA Bus Lines',
            departureStation: 'Bến xe Miền Đông Mới',
            arrivalStation: 'Bến xe Liên Tỉnh Đà Lạt',
            departureTime: '2026-12-01T08:00:00',
            arrivalTime: '2026-12-01T14:30:00',
            basePrice: 320000,
            status: 'SCHEDULED'
          },
          {
            id: 2,
            tripCode: 'SG-DL-1030',
            operatorName: 'Thành Bưởi Limousine',
            departureStation: 'Bến xe Miền Đông Mới',
            arrivalStation: 'Bến xe Liên Tỉnh Đà Lạt',
            departureTime: '2026-12-01T10:30:00',
            arrivalTime: '2026-12-01T16:45:00',
            basePrice: 450000,
            status: 'SCHEDULED'
          }
        ]
      })
    })
  })

  // 13. Mock settings
  await page.route('**/api/v1/admin/settings*', async (route: any) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'OK',
        data: {
          platformName: 'VeloBus Enterprise Ticketing',
          defaultCommissionRate: 10,
          ticketHoldTimeoutMinutes: 10,
          turnaroundBufferMinutes: 30,
          escrowSettlementDelayHours: 24
        }
      })
    })
  })
}

async function loginAsAdmin(page: any) {
  const token = makeE2eJwt('ROLE_ADMIN', 'admin')
  const user = {
    id: 1,
    username: 'admin',
    role: 'ROLE_ADMIN',
    customRole: 'ROLE_ADMIN',
    roleName: 'Quản trị viên tối cao',
    permissions: [
      'PAYMENT_REPORT_VIEW', 'PAYMENT_LIST_VIEW', 'PAYMENT_RECONCILE_RESOLVE',
      'OPERATOR_VIEW', 'OPERATOR_CREATE_UPDATE', 'OPERATOR_APPROVE_REJECT', 'OPERATOR_SUSPEND', 'OPERATOR_COMMISSION_MANAGE',
      'WITHDRAWAL_VIEW', 'WITHDRAWAL_APPROVE', 'WITHDRAWAL_REJECT',
      'BANNER_VIEW', 'BANNER_CREATE_DELETE', 'BANNER_APPROVE_REJECT',
      'USER_VIEW', 'USER_CREATE_UPDATE_DELETE', 'USER_STATUS_LOCK', 'USER_PASSWORD_RESET', 'USER_ROLE_ASSIGN', 'ROLE_MANAGE_CRUD',
      'BOOKING_VIEW', 'BOOKING_FORCE_REFUND',
      'STATION_VIEW', 'STATION_CREATE_UPDATE_DELETE', 'TRIP_MANAGE_CRUD', 'SYSTEM_SETTINGS_MANAGE'
    ]
  }
  await page.evaluate(({ token, user }: any) => {
    localStorage.setItem('velobus_access_token', token)
    localStorage.setItem('velobus_user', JSON.stringify(user))
  }, { token, user })
}

async function setDarkMode(page: any, enabled: boolean) {
  await page.evaluate((isDark: boolean) => {
    if (isDark) {
      document.documentElement.classList.add('dark')
    } else {
      document.documentElement.classList.remove('dark')
    }
  }, enabled)
  await page.waitForTimeout(300)
}

async function main() {
  const server = await ensureServer()

  console.log('Starting Admin Navigation Refactor screenshot capture against ' + BASE_URL)
  const browser = await chromium.launch({ headless: true })

  try {
    // -------------------------------------------------------------
    // Viewport 1: Desktop Large 1440x900 (Expanded 256px Sidebar)
    // -------------------------------------------------------------
    console.log('Capturing Viewport 1440x900...')
    const dtCtx = await browser.newContext({ viewport: { width: 1440, height: 900 } })
    const dtPage = await dtCtx.newPage()
    await setupSyntheticMocks(dtPage)
    await dtPage.goto(BASE_URL + '/login')
    await loginAsAdmin(dtPage)

    const destinations = [
      { path: '/admin', file: '01-admin-dashboard-1440.png' },
      { path: '/admin/bookings', file: '02-admin-bookings-1440.png' },
      { path: '/admin/trips', file: '03-admin-trips-1440.png' },
      { path: '/admin/stations', file: '04-admin-stations-1440.png' },
      { path: '/admin/operators', file: '05-admin-operators-1440.png' },
      { path: '/admin/payments', file: '06-admin-payments-1440.png' },
      { path: '/admin/withdrawals', file: '07-admin-withdrawals-1440.png' },
      { path: '/admin/banners', file: '08-admin-banners-1440.png' },
      { path: '/admin/users', file: '09-admin-users-1440.png' },
      { path: '/admin/roles', file: '10-admin-roles-1440.png' },
      { path: '/admin/settings', file: '11-admin-settings-1440.png' }
    ]

    for (const dest of destinations) {
      await dtPage.goto(BASE_URL + dest.path)
      await dtPage.waitForLoadState('networkidle')
      await dtPage.screenshot({ path: path.join(TARGET_DIR, dest.file) })
    }

    // Dark mode sample on Dashboard
    await dtPage.goto(BASE_URL + '/admin')
    await dtPage.waitForLoadState('networkidle')
    await setDarkMode(dtPage, true)
    await dtPage.screenshot({ path: path.join(TARGET_DIR, '12-admin-dashboard-dark-1440.png') })
    await setDarkMode(dtPage, false)
    await dtCtx.close()

    // -------------------------------------------------------------
    // Viewport 2: Desktop Standard 1280x800
    // -------------------------------------------------------------
    console.log('Capturing Viewport 1280x800...')
    const stdCtx = await browser.newContext({ viewport: { width: 1280, height: 800 } })
    const stdPage = await stdCtx.newPage()
    await setupSyntheticMocks(stdPage)
    await stdPage.goto(BASE_URL + '/login')
    await loginAsAdmin(stdPage)

    await stdPage.goto(BASE_URL + '/admin')
    await stdPage.waitForLoadState('networkidle')
    await stdPage.screenshot({ path: path.join(TARGET_DIR, '13-admin-dashboard-1280.png') })

    await stdPage.goto(BASE_URL + '/admin/payments')
    await stdPage.waitForLoadState('networkidle')
    await stdPage.screenshot({ path: path.join(TARGET_DIR, '14-admin-payments-1280.png') })
    await stdCtx.close()

    // -------------------------------------------------------------
    // Viewport 3: Desktop Compact 1024x768 (Collapsed 64px Sidebar)
    // -------------------------------------------------------------
    console.log('Capturing Viewport 1024x768...')
    const cmpCtx = await browser.newContext({ viewport: { width: 1024, height: 768 } })
    const cmpPage = await cmpCtx.newPage()
    await setupSyntheticMocks(cmpPage)
    await cmpPage.goto(BASE_URL + '/login')
    await loginAsAdmin(cmpPage)

    await cmpPage.goto(BASE_URL + '/admin')
    await cmpPage.waitForLoadState('networkidle')
    const collapseBtn = cmpPage.locator('button[aria-label="Thu gọn menu"]')
    if (await collapseBtn.isVisible()) {
      await collapseBtn.click()
      await cmpPage.waitForTimeout(300)
    }
    await cmpPage.screenshot({ path: path.join(TARGET_DIR, '15-admin-dashboard-1024-collapsed.png') })

    await cmpPage.goto(BASE_URL + '/admin/bookings')
    await cmpPage.waitForLoadState('networkidle')
    await cmpPage.screenshot({ path: path.join(TARGET_DIR, '16-admin-bookings-1024-collapsed.png') })
    await cmpCtx.close()

    // -------------------------------------------------------------
    // Viewport 4: Tablet Portrait 768x1024
    // -------------------------------------------------------------
    console.log('Capturing Viewport 768x1024...')
    const tabCtx = await browser.newContext({ viewport: { width: 768, height: 1024 } })
    const tabPage = await tabCtx.newPage()
    await setupSyntheticMocks(tabPage)
    await tabPage.goto(BASE_URL + '/login')
    await loginAsAdmin(tabPage)

    await tabPage.goto(BASE_URL + '/admin')
    await tabPage.waitForLoadState('networkidle')
    await tabPage.screenshot({ path: path.join(TARGET_DIR, '17-admin-dashboard-768-tablet.png') })
    await tabCtx.close()

    // -------------------------------------------------------------
    // Viewport 5: Mobile 375x812
    // -------------------------------------------------------------
    console.log('Capturing Viewport 375x812...')
    const mobCtx = await browser.newContext({ viewport: { width: 375, height: 812 } })
    const mobPage = await mobCtx.newPage()
    await setupSyntheticMocks(mobPage)
    await mobPage.goto(BASE_URL + '/login')
    await loginAsAdmin(mobPage)

    await mobPage.goto(BASE_URL + '/admin')
    await mobPage.waitForLoadState('networkidle')
    await mobPage.screenshot({ path: path.join(TARGET_DIR, '18-admin-dashboard-375-mobile.png') })

    // Open mobile drawer to show all 5 navigation groups
    const menuBtn = mobPage.locator('header button').first()
    if (await menuBtn.isVisible()) {
      await menuBtn.click()
      await mobPage.waitForTimeout(400)
      await mobPage.screenshot({ path: path.join(TARGET_DIR, '19-admin-mobile-drawer-open-375.png') })
    }

    await mobPage.goto(BASE_URL + '/admin/payments')
    await mobPage.waitForLoadState('networkidle')
    await mobPage.screenshot({ path: path.join(TARGET_DIR, '20-admin-payments-375-mobile.png') })
    await mobCtx.close()

    console.log('Successfully captured all 20 admin navigation screenshots!')
  } finally {
    await browser.close()
    if (server) {
      server.kill()
    }
  }
}

main().catch((err) => {
  console.error('Screenshot capture failed:', err)
  process.exit(1)
})
