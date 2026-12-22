import { describe, it, expect, vi } from 'vitest'
import { validateAndSortWaypoints } from '../routing/waypoint-validator'
import { normalizeOsrmResponse, toLeafletLatLngs } from '../routing/route-normalizer'
import { RouteCache, buildRouteCacheKey } from '../routing/route-cache'
import { OsrmRoutingAdapter } from '../routing/osrm.adapter'
import { RoutingError } from '../routing/route-error'
import type { RouteResult, RouteWaypoint } from '../routing/routing.interface'

describe('MAP-001 Frontend Routing Layer', () => {
  it('validates and sorts ordered waypoints cleanly', () => {
    const sorted = validateAndSortWaypoints([
      { id: 'arr', name: 'Đà Lạt', order: 2, latitude: 11.9267, longitude: 108.4452 },
      { id: 'mid', name: 'Bảo Lộc', order: 1, latitude: 11.5479, longitude: 107.8077 },
      { id: 'dep', name: 'HCM', order: 0, latitude: 10.8794, longitude: 106.8141 }
    ])
    expect(sorted.map(w => w.id)).toEqual(['dep', 'mid', 'arr'])

    expect(() => validateAndSortWaypoints([{ id: 'only', name: 'A', order: 0, latitude: 10, longitude: 106 }])).toThrow(RoutingError)
    expect(() =>
      validateAndSortWaypoints([
        { id: 'a', name: 'A', order: 0, latitude: 95, longitude: 106 },
        { id: 'b', name: 'B', order: 1, latitude: 11, longitude: 108 }
      ])
    ).toThrow(RoutingError)
  })

  it('normalizes OSRM GeoJSON [lng, lat] to Leaflet [lat, lng] and detects snapping warnings', () => {
    const waypoints: RouteWaypoint[] = [
      { id: 'dep', name: 'HCM', order: 0, latitude: 10.8794, longitude: 106.8141 },
      { id: 'arr', name: 'Đà Lạt', order: 1, latitude: 11.9267, longitude: 108.4452 }
    ]
    const raw = {
      code: 'Ok',
      waypoints: [
        { location: [106.8142, 10.8795] },
        { location: [108.55, 11.99] } // > 5km displaced
      ],
      routes: [
        {
          distance: 305400,
          duration: 19800,
          geometry: {
            type: 'LineString',
            coordinates: [
              [106.8142, 10.8795],
              [107.5, 11.4],
              [108.55, 11.99]
            ]
          },
          legs: [{ distance: 305400, duration: 19800, summary: 'QL20' }]
        }
      ]
    }
    const result = normalizeOsrmResponse(raw, waypoints, 'v1', 5000)
    expect(result.distanceMeters).toBe(305400)
    expect(result.durationSeconds).toBe(19800)
    expect(result.snappingWarnings.length).toBe(1)
    expect(toLeafletLatLngs(result.geometry)).toEqual([
      [10.8795, 106.8142],
      [11.4, 107.5],
      [11.99, 108.55]
    ])
  })

  it('enforces bounded LRU and TTL expiration in RouteCache', () => {
    const cache = new RouteCache(1000, 2)
    const dummy = { distanceMeters: 100 } as RouteResult
    cache.set('k1', dummy, 100)
    cache.set('k2', dummy, 100)
    expect(cache.get('k1', 200)).toBeTruthy()
    cache.set('k3', dummy, 200) // evicts k2 (oldest)
    expect(cache.get('k2', 300)).toBeNull()
    expect(cache.get('k1', 1500)).toBeNull() // expired

    const keyA = buildRouteCacheKey(
      [
        { id: '1', name: 'A', order: 0, latitude: 10, longitude: 106 },
        { id: '2', name: 'B', order: 1, latitude: 11, longitude: 108 }
      ],
      'driving',
      'v1'
    )
    const keyB = buildRouteCacheKey(
      [
        { id: '2', name: 'B', order: 0, latitude: 11, longitude: 108 },
        { id: '1', name: 'A', order: 1, latitude: 10, longitude: 106 }
      ],
      'driving',
      'v1'
    )
    expect(keyA).not.toBe(keyB)
  })

  it('OsrmRoutingAdapter handles success with caching and maps NoRoute error', async () => {
    const fetchSpy = vi.fn().mockResolvedValueOnce({
      ok: true,
      json: async () => ({
        code: 'Ok',
        waypoints: [{ location: [106.8141, 10.8794] }, { location: [108.4452, 11.9267] }],
        routes: [
          {
            distance: 300000,
            duration: 18000,
            geometry: {
              type: 'LineString',
              coordinates: [
                [106.8141, 10.8794],
                [108.4452, 11.9267]
              ]
            },
            legs: [{ distance: 300000, duration: 18000 }]
          }
        ]
      })
    })
    vi.stubGlobal('fetch', fetchSpy)

    const adapter = new OsrmRoutingAdapter({ baseUrl: 'http://localhost:5000', cache: new RouteCache() })
    const req = {
      profile: 'driving' as const,
      waypoints: [
        { id: 'dep', name: 'HCM', order: 0, latitude: 10.8794, longitude: 106.8141 },
        { id: 'arr', name: 'DL', order: 1, latitude: 11.9267, longitude: 108.4452 }
      ]
    }
    const r1 = await adapter.calculateRoute(req)
    const r2 = await adapter.calculateRoute(req)
    expect(r1.distanceMeters).toBe(300000)
    expect(r2.distanceMeters).toBe(300000)
    expect(fetchSpy).toHaveBeenCalledTimes(1)

    fetchSpy.mockResolvedValueOnce({
      ok: true,
      json: async () => ({ code: 'NoRoute', message: 'Impossible route' })
    })
    await expect(
      adapter.calculateRoute({
        profile: 'driving',
        waypoints: [
          { id: 'dep', name: 'HCM', order: 0, latitude: 10.0, longitude: 106.0 },
          { id: 'arr', name: 'IS', order: 1, latitude: 16.5, longitude: 112.0 }
        ]
      })
    ).rejects.toMatchObject({ code: 'NO_ROUTE' })

    vi.unstubAllGlobals()
  })
})
