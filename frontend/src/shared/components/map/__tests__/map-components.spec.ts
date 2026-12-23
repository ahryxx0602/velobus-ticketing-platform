import { describe, it, expect, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import TripRouteMap from '../TripRouteMap.vue'
import StationPickerMap from '../StationPickerMap.vue'

vi.mock('leaflet', () => {
  const layerGroupMock = () => ({
    addTo: vi.fn().mockReturnThis(),
    clearLayers: vi.fn()
  })
  const markerMock = {
    bindPopup: vi.fn().mockReturnThis(),
    on: vi.fn().mockReturnThis(),
    addTo: vi.fn().mockReturnThis()
  }
  const mapMock = {
    on: vi.fn(),
    off: vi.fn(),
    getZoom: vi.fn(() => 6),
    createPane: vi.fn(() => ({ style: {} })),
    getPane: vi.fn(() => undefined),
    fitBounds: vi.fn(),
    setView: vi.fn(),
    invalidateSize: vi.fn(),
    remove: vi.fn()
  }
  return {
    default: {
      map: vi.fn(() => mapMock),
      tileLayer: vi.fn(() => ({ addTo: vi.fn(), on: vi.fn() })),
      layerGroup: vi.fn(layerGroupMock),
      divIcon: vi.fn(() => ({})),
      marker: vi.fn(() => markerMock),
      circleMarker: vi.fn(() => markerMock),
      polyline: vi.fn(() => ({ addTo: vi.fn() })),
      polygon: vi.fn(() => ({ addTo: vi.fn() })),
      geoJSON: vi.fn(() => ({ addTo: vi.fn() })),
      latLngBounds: vi.fn(() => ({}))
    }
  }
})

describe('Leaflet Map Components', () => {
  it('TripRouteMap renders fallback card when departure/arrival coordinates are missing', () => {
    const wrapper = mount(TripRouteMap, {
      props: {
        departure: { code: 'BXMDM', name: 'Bến xe Miền Đông Mới', latitude: null, longitude: null },
        arrival: { code: 'BXDL', name: 'Bến xe Đà Lạt', latitude: null, longitude: null }
      }
    })
    expect(wrapper.find('[data-testid="trip-route-map-fallback"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="leaflet-map-container"]').exists()).toBe(false)
  })

  it('TripRouteMap renders LeafletMap and calculates Haversine distance when coordinates are present', () => {
    const wrapper = mount(TripRouteMap, {
      props: {
        departure: { code: 'BXMDM', name: 'Bến xe Miền Đông Mới', city: 'Hồ Chí Minh', latitude: 10.8794, longitude: 106.8141 },
        arrival: { code: 'BXDL', name: 'Bến xe Liên tỉnh Đà Lạt', city: 'Đà Lạt', latitude: 11.9267, longitude: 108.4452 }
      }
    })
    expect(wrapper.find('[data-testid="leaflet-map-container"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('km')
  })

  it('StationPickerMap renders inside isolate z-0 container without throwing in happy-dom and registers only 1 tile layer', async () => {
    const L = (await import('leaflet')).default
    vi.mocked(L.tileLayer).mockClear()
    const wrapper = mount(StationPickerMap, {
      props: {
        stations: [
          { id: 'BXMDM', code: 'BXMDM', name: 'Bến xe Miền Đông Mới', province: 'Hồ Chí Minh', latitude: 10.8794, longitude: 106.8141 }
        ],
        selectedLat: '10.8794',
        selectedLng: '106.8141',
        selectedName: 'Bến xe Miền Đông Mới'
      }
    })
    const container = wrapper.find('[data-testid="leaflet-map-container"]')
    expect(container.exists()).toBe(true)
    expect(container.classes()).toContain('isolate')
    expect(container.classes()).toContain('z-0')
    expect(vi.mocked(L.tileLayer)).toHaveBeenCalledTimes(1)
  })
})
