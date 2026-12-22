import { ROUTING_CONFIG } from '../config/routing.config'
import { RouteCache, buildRouteCacheKey } from './route-cache'
import { RoutingError, mapOsrmCodeToRouteError } from './route-error'
import { normalizeOsrmResponse } from './route-normalizer'
import { validateAndSortWaypoints } from './waypoint-validator'
import type { RouteRequest, RouteResult, RoutingProvider } from './routing.interface'

export class OsrmRoutingAdapter implements RoutingProvider {
  private readonly baseUrl: string
  private readonly datasetVersion: string
  private readonly timeoutMs: number
  private readonly cache: RouteCache

  constructor(options?: {
    baseUrl?: string
    datasetVersion?: string
    timeoutMs?: number
    cache?: RouteCache
  }) {
    this.baseUrl = (options?.baseUrl || ROUTING_CONFIG.osrmBaseUrl).replace(/\/+$/, '')
    this.datasetVersion = options?.datasetVersion || ROUTING_CONFIG.datasetVersion
    this.timeoutMs = options?.timeoutMs ?? ROUTING_CONFIG.timeoutMs
    this.cache = options?.cache || new RouteCache()
  }

  async calculateRoute(request: RouteRequest): Promise<RouteResult> {
    const ordered = validateAndSortWaypoints(request.waypoints)
    const cacheKey = buildRouteCacheKey(ordered, request.profile, this.datasetVersion)
    const cached = this.cache.get(cacheKey)
    if (cached) {
      return cached
    }

    if (typeof fetch === 'undefined') {
      throw new RoutingError('NETWORK_ERROR', 'Trình duyệt hoặc môi trường hiện tại không hỗ trợ fetch.')
    }

    // OSRM expects longitude,latitude
    const coordStr = ordered.map(w => `${w.longitude},${w.latitude}`).join(';')
    const url = `${this.baseUrl}/route/v1/${request.profile}/${coordStr}?overview=full&geometries=geojson&steps=true&alternatives=false`

    const controller = new AbortController()
    let timedOut = false
    const onExternalAbort = () => controller.abort()
    if (request.signal) {
      if (request.signal.aborted) {
        throw new RoutingError('ABORTED', 'Yêu cầu tính lộ trình đã bị hủy.')
      }
      request.signal.addEventListener('abort', onExternalAbort, { once: true })
    }
    const timer = globalThis.setTimeout(() => {
      timedOut = true
      controller.abort()
    }, this.timeoutMs)

    try {
      const resp = await fetch(url, { signal: controller.signal })
      let json: any = null
      try {
        json = await resp.json()
      } catch {
        if (!resp.ok) {
          throw new RoutingError('HTTP_ERROR', `Máy chủ OSRM trả về lỗi HTTP ${resp.status}`, resp.status)
        }
        throw new RoutingError('MALFORMED_RESPONSE', 'Không thể đọc JSON từ máy chủ định tuyến OSRM.')
      }

      if (!resp.ok) {
        if (json?.code) {
          throw mapOsrmCodeToRouteError(json.code, json.message)
        }
        throw new RoutingError('HTTP_ERROR', `Máy chủ OSRM trả về lỗi HTTP ${resp.status}`, resp.status)
      }

      if (json?.code !== 'Ok') {
        throw mapOsrmCodeToRouteError(json?.code, json?.message)
      }

      const normalized = normalizeOsrmResponse(json, ordered, this.datasetVersion)
      this.cache.set(cacheKey, normalized)
      return normalized
    } catch (err: any) {
      if (err instanceof RoutingError) {
        throw err
      }
      if (err?.name === 'AbortError') {
        if (timedOut) {
          throw new RoutingError('TIMEOUT', 'Quá thời gian chờ phản hồi từ máy chủ định tuyến đường bộ.')
        }
        throw new RoutingError('ABORTED', 'Yêu cầu tính lộ trình đã bị hủy.')
      }
      throw new RoutingError('NETWORK_ERROR', err?.message || 'Không thể kết nối đến máy chủ định tuyến đường bộ.')
    } finally {
      globalThis.clearTimeout(timer)
      if (request.signal) {
        request.signal.removeEventListener('abort', onExternalAbort)
      }
    }
  }
}

export const defaultOsrmAdapter = new OsrmRoutingAdapter()
