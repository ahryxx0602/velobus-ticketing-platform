export interface RouteWaypoint {
  id: string
  name: string
  order: number
  latitude: number
  longitude: number
}

export interface RouteRequest {
  waypoints: RouteWaypoint[]
  profile: 'driving'
  signal?: AbortSignal
}

export interface SnappedWaypoint {
  id: string
  name: string
  requestedLatitude: number
  requestedLongitude: number
  snappedLatitude: number
  snappedLongitude: number
  snapDistanceMeters: number
}

export interface RouteLeg {
  distanceMeters: number
  durationSeconds: number
  summary?: string
}

export interface GeoJsonLineString {
  type: 'LineString'
  coordinates: [number, number][] // [longitude, latitude]
}

export interface RouteResult {
  geometry: GeoJsonLineString
  distanceMeters: number
  durationSeconds: number
  waypoints: SnappedWaypoint[]
  legs: RouteLeg[]
  snappingWarnings: string[]
  provider: 'OSRM'
  datasetVersion: string
}

export interface RoutingProvider {
  calculateRoute(request: RouteRequest): Promise<RouteResult>
}
