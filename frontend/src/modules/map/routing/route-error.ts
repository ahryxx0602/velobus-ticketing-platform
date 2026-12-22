export type RouteErrorCode =
  | 'VALIDATION_ERROR'
  | 'NO_ROUTE'
  | 'NO_SEGMENT'
  | 'INVALID_URL'
  | 'INVALID_SERVICE'
  | 'INVALID_VERSION'
  | 'INVALID_PROFILE'
  | 'INVALID_QUERY'
  | 'TOO_BIG'
  | 'HTTP_ERROR'
  | 'NETWORK_ERROR'
  | 'TIMEOUT'
  | 'ABORTED'
  | 'MALFORMED_RESPONSE'

export class RoutingError extends Error {
  public readonly code: RouteErrorCode
  public readonly statusCode?: number

  constructor(code: RouteErrorCode, message: string, statusCode?: number) {
    super(message)
    this.name = 'RoutingError'
    this.code = code
    this.statusCode = statusCode
  }
}

export function mapOsrmCodeToRouteError(osrmCode: string | undefined, message?: string): RoutingError {
  switch (osrmCode) {
    case 'NoRoute':
      return new RoutingError('NO_ROUTE', message || 'Không tìm thấy tuyến đường bộ phù hợp giữa các điểm dừng.')
    case 'NoSegment':
      return new RoutingError('NO_SEGMENT', message || 'Điểm dừng nằm quá xa mạng lưới đường bộ.')
    case 'InvalidUrl':
      return new RoutingError('INVALID_URL', message || 'Đường dẫn yêu cầu OSRM không hợp lệ.')
    case 'InvalidService':
      return new RoutingError('INVALID_SERVICE', message || 'Dịch vụ OSRM không hợp lệ.')
    case 'InvalidVersion':
      return new RoutingError('INVALID_VERSION', message || 'Phiên bản API OSRM không được hỗ trợ.')
    case 'InvalidProfile':
      return new RoutingError('INVALID_PROFILE', message || 'Profile định tuyến không hợp lệ.')
    case 'InvalidQuery':
      return new RoutingError('INVALID_QUERY', message || 'Tham số truy vấn định tuyến không hợp lệ.')
    case 'TooBig':
      return new RoutingError('TOO_BIG', message || 'Số lượng điểm dừng vượt quá giới hạn của máy chủ định tuyến.')
    default:
      return new RoutingError('MALFORMED_RESPONSE', message || `Phản hồi không xác định từ OSRM: ${osrmCode || 'Unknown'}`)
  }
}
