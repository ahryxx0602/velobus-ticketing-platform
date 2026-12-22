import { ROUTING_CONFIG } from '../config/routing.config'
import { RoutingError } from './route-error'
import { haversineDistanceMeters } from './waypoint-validator'
import type { GeoJsonLineString, RouteLeg, RouteResult, RouteWaypoint, SnappedWaypoint } from './routing.interface'

export function toLeafletLatLngs(geometry: GeoJsonLineString): [number, number][] {
  return (geometry?.coordinates || []).map(([lng, lat]) => [lat, lng])
}

export function normalizeOsrmResponse(
  raw: any,
  orderedWaypoints: RouteWaypoint[],
  datasetVersion: string = ROUTING_CONFIG.datasetVersion,
  snappingThresholdMeters: number = ROUTING_CONFIG.snappingDistanceWarningMeters
): RouteResult {
  const route = raw?.routes?.[0]
  if (!route || !route.geometry || route.geometry.type !== 'LineString' || !Array.isArray(route.geometry.coordinates) || route.geometry.coordinates.length < 2) {
    throw new RoutingError('MALFORMED_RESPONSE', 'Dữ liệu hình học tuyến đường từ OSRM không hợp lệ.')
  }

  const distanceMeters = Number(route.distance)
  const durationSeconds = Number(route.duration)
  if (!Number.isFinite(distanceMeters) || distanceMeters < 0 || !Number.isFinite(durationSeconds) || durationSeconds < 0) {
    throw new RoutingError('MALFORMED_RESPONSE', 'Khoảng cách hoặc thời gian từ OSRM không hợp lệ.')
  }

  const rawWaypoints = Array.isArray(raw.waypoints) ? raw.waypoints : []
  if (rawWaypoints.length !== orderedWaypoints.length) {
    throw new RoutingError('MALFORMED_RESPONSE', 'Số lượng điểm dừng trả về từ OSRM không khớp yêu cầu.')
  }

  const snappingWarnings: string[] = []
  const snappedWaypoints: SnappedWaypoint[] = orderedWaypoints.map((wp, idx) => {
    const snappedLoc = rawWaypoints[idx]?.location
    if (!Array.isArray(snappedLoc) || snappedLoc.length < 2) {
      throw new RoutingError('MALFORMED_RESPONSE', `Thiếu tọa độ snap cho điểm dừng ${wp.name}`)
    }
    const snappedLng = Number(snappedLoc[0])
    const snappedLat = Number(snappedLoc[1])
    const snapDistanceMeters = Math.round(haversineDistanceMeters(wp.latitude, wp.longitude, snappedLat, snappedLng))
    if (snapDistanceMeters > snappingThresholdMeters) {
      snappingWarnings.push(`Điểm "${wp.name}" cách đường bộ ~${Math.round(snapDistanceMeters / 1000)} km`)
    }
    return {
      id: wp.id,
      name: wp.name,
      requestedLatitude: wp.latitude,
      requestedLongitude: wp.longitude,
      snappedLatitude: snappedLat,
      snappedLongitude: snappedLng,
      snapDistanceMeters
    }
  })

  const rawLegs = Array.isArray(route.legs) ? route.legs : []
  const legs: RouteLeg[] = rawLegs.map((leg: any) => ({
    distanceMeters: Number.isFinite(Number(leg?.distance)) ? Number(leg.distance) : 0,
    durationSeconds: Number.isFinite(Number(leg?.duration)) ? Number(leg.duration) : 0,
    summary: typeof leg?.summary === 'string' ? leg.summary : undefined
  }))

  return {
    geometry: {
      type: 'LineString',
      coordinates: route.geometry.coordinates.map((c: [number, number]) => [Number(c[0]), Number(c[1])])
    },
    distanceMeters,
    durationSeconds,
    waypoints: snappedWaypoints,
    legs,
    snappingWarnings,
    provider: 'OSRM',
    datasetVersion
  }
}
