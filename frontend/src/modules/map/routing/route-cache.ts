import { ROUTING_CONFIG } from '../config/routing.config'
import type { RouteResult, RouteWaypoint } from './routing.interface'

interface CacheEntry {
  value: RouteResult
  expiresAt: number
}

export function buildRouteCacheKey(
  waypoints: RouteWaypoint[],
  profile: string,
  datasetVersion: string
): string {
  const coordsPart = waypoints
    .map(w => `${w.order}:${w.latitude.toFixed(6)},${w.longitude.toFixed(6)}`)
    .join('|')
  return `${datasetVersion}::${profile}::${coordsPart}`
}

export class RouteCache {
  private readonly store = new Map<string, CacheEntry>()
  private readonly ttlMs: number
  private readonly maxEntries: number

  constructor(
    ttlMs: number = ROUTING_CONFIG.cacheTtlMs,
    maxEntries: number = ROUTING_CONFIG.cacheMaxEntries
  ) {
    this.ttlMs = ttlMs
    this.maxEntries = maxEntries
  }

  get(key: string, now: number = Date.now()): RouteResult | null {
    const entry = this.store.get(key)
    if (!entry) return null
    if (now > entry.expiresAt) {
      this.store.delete(key)
      return null
    }
    // Refresh LRU order
    this.store.delete(key)
    this.store.set(key, entry)
    return entry.value
  }

  set(key: string, value: RouteResult, now: number = Date.now()): void {
    if (this.store.has(key)) {
      this.store.delete(key)
    } else if (this.store.size >= this.maxEntries) {
      const oldestKey = this.store.keys().next().value
      if (oldestKey !== undefined) {
        this.store.delete(oldestKey)
      }
    }
    this.store.set(key, {
      value,
      expiresAt: now + this.ttlMs
    })
  }

  clear(): void {
    this.store.clear()
  }

  get size(): number {
    return this.store.size
  }
}
