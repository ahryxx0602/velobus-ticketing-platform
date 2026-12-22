export interface MapFeatureConfig {
  vietnamMask: boolean
  customIslandLabels: boolean
  osrmRouting: boolean
  waypointRouting: boolean
}

export const mapFeatureFlags: MapFeatureConfig = {
  vietnamMask: import.meta.env.VITE_MAP_VIETNAM_MASK !== 'false',
  customIslandLabels: import.meta.env.VITE_MAP_CUSTOM_ISLAND_LABELS !== 'false',
  osrmRouting: import.meta.env.VITE_ENABLE_OSRM_ROUTING !== 'false',
  waypointRouting: import.meta.env.VITE_MAP_WAYPOINT_ROUTING !== 'false'
}
