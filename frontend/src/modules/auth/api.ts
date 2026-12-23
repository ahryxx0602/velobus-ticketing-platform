import httpClient from '@/shared/api/httpClient'
import type {
  ApiResponse,
  AuditLogQueryParams,
  PageResponse,
  PersonalActivityLogDto,
} from '@/types/api'
import type {
  AuthResponse,
  AuthUserSession,
  LoginCredentials,
  RegisterPayload,
  TelegramLinkTokenResponse,
} from '@/types/auth'

export const authApi = {
  login(credentials: LoginCredentials | Record<string, any>) {
    return httpClient.post<ApiResponse<AuthResponse>>('/auth/login', credentials)
  },
  register(payload: RegisterPayload | Record<string, any>) {
    return httpClient.post<ApiResponse<AuthResponse>>('/auth/register', payload)
  },
  getMe() {
    return httpClient.get<ApiResponse<AuthUserSession>>('/auth/me')
  },
  generateTelegramOtp() {
    return httpClient.post<ApiResponse<TelegramLinkTokenResponse>>('/notifications/telegram/link-token')
  },
  getMyActivityLogs(params: Omit<AuditLogQueryParams, 'scope'>) {
    return httpClient.get<ApiResponse<PageResponse<PersonalActivityLogDto>>>('/auth/me/activity-logs', { params })
  },
}
