export const ROUTING_CONFIG = {
  osrmBaseUrl: (import.meta.env.VITE_OSRM_BASE_URL || 'https://router.project-osrm.org').replace(/\/+$/, ''),
  profile: 'driving' as const,
  datasetVersion: import.meta.env.VITE_OSRM_DATASET_VERSION || 'vietnam-osm-v1',
  timeoutMs: 4500,
  maxWaypoints: 25,
  snappingDistanceWarningMeters: 5000,
  cacheTtlMs: 15 * 60 * 1000, // 15 phút
  cacheMaxEntries: 100
} as const
