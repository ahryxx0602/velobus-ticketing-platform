import { ROUTING_CONFIG } from '../config/routing.config'
import { RoutingError } from './route-error'
import type { RouteWaypoint } from './routing.interface'

export function haversineDistanceMeters(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const toRad = (deg: number) => (deg * Math.PI) / 180
  const R = 6371000
  const dLat = toRad(lat2 - lat1)
  const dLon = toRad(lon2 - lon1)
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
  return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
}

export function validateAndSortWaypoints(
  waypoints: RouteWaypoint[],
  maxWaypoints: number = ROUTING_CONFIG.maxWaypoints
): RouteWaypoint[] {
  if (!Array.isArray(waypoints) || waypoints.length < 2) {
    throw new RoutingError('VALIDATION_ERROR', 'Cần ít nhất 2 điểm dừng (điểm đi và điểm đến) để tính lộ trình.')
  }
  if (waypoints.length > maxWaypoints) {
    throw new RoutingError('TOO_BIG', `Số lượng điểm dừng (${waypoints.length}) vượt quá giới hạn (${maxWaypoints}).`)
  }

  const seenIds = new Set<string>()
  const seenOrders = new Set<number>()

  for (const wp of waypoints) {
    if (!wp || !wp.id || typeof wp.id !== 'string' || !wp.id.trim()) {
      throw new RoutingError('VALIDATION_ERROR', 'Mỗi điểm dừng phải có mã định danh (id) hợp lệ.')
    }
    if (seenIds.has(wp.id)) {
      throw new RoutingError('VALIDATION_ERROR', `Trùng mã điểm dừng: ${wp.id}`)
    }
    seenIds.add(wp.id)

    if (!Number.isFinite(wp.order)) {
      throw new RoutingError('VALIDATION_ERROR', `Thứ tự (order) không hợp lệ tại điểm ${wp.id}`)
    }
    if (seenOrders.has(wp.order)) {
      throw new RoutingError('VALIDATION_ERROR', `Trùng thứ tự điểm dừng: ${wp.order}`)
    }
    seenOrders.add(wp.order)

    if (!Number.isFinite(wp.latitude) || wp.latitude < -90 || wp.latitude > 90) {
      throw new RoutingError('VALIDATION_ERROR', `Vĩ độ không hợp lệ tại điểm ${wp.name || wp.id}`)
    }
    if (!Number.isFinite(wp.longitude) || wp.longitude < -180 || wp.longitude > 180) {
      throw new RoutingError('VALIDATION_ERROR', `Kinh độ không hợp lệ tại điểm ${wp.name || wp.id}`)
    }
  }

  return [...waypoints].sort((a, b) => a.order - b.order)
}
