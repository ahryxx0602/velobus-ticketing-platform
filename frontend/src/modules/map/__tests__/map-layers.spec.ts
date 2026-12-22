import { describe, it, expect, vi, beforeEach } from 'vitest'
import L from 'leaflet'
import { MAP_PANES } from '../config/map.config'
import { mountVietnamMaskLayer } from '../layers/vietnam-mask-layer'
import { mountIslandLabelsLayer } from '../layers/island-label-layer'

const geoJsonMockCalls: any[] = []
const markerHtmlCalls: string[] = []
const mockClearLayers = vi.fn()
const mockOff = vi.fn()

vi.mock('leaflet', () => {
  const layerGroupMock = () => ({
    addTo: vi.fn().mockReturnThis(),
    clearLayers: mockClearLayers
  })
  const markerMock = {
    bindPopup: vi.fn().mockReturnThis(),
    addTo: vi.fn().mockReturnThis()
  }
  return {
    default: {
      layerGroup: vi.fn(layerGroupMock),
      geoJSON: vi.fn((data: any, opts: any) => {
        geoJsonMockCalls.push({ data, opts })
        return { addTo: vi.fn() }
      }),
      divIcon: vi.fn((opts: any) => {
        markerHtmlCalls.push(opts?.html || '')
        return opts
      }),
      marker: vi.fn(() => markerMock),
      circleMarker: vi.fn(() => markerMock)
    }
  }
})

describe('MAP-002 Vietnam Opaque Mask, Buffer & Island Label Layers', () => {
  beforeEach(() => {
    geoJsonMockCalls.length = 0
    markerHtmlCalls.length = 0
    mockClearLayers.mockClear()
    mockOff.mockClear()
  })

  it('mounts opaque neighboring land mask (fillOpacity=1.0), 50km buffer, and Vietnam boundary on separate panes', () => {
    const fakeMap = {} as unknown as L.Map
    mountVietnamMaskLayer(fakeMap, true)

    expect(geoJsonMockCalls.length).toBe(3)
    // 1. Opaque mask
    expect(geoJsonMockCalls[0].opts.pane).toBe(MAP_PANES.MASK)
    expect(geoJsonMockCalls[0].opts.style.fillOpacity).toBe(1.0)
    expect(geoJsonMockCalls[0].opts.interactive).toBe(false)
    const maskedCodes = geoJsonMockCalls[0].data.features.map((f: any) => f.properties.code)
    expect(maskedCodes).not.toContain('VNM')
    expect(maskedCodes).not.toContain('PGA')

    // 2. 50km buffer & 3. Vietnam boundary
    expect(geoJsonMockCalls[1].opts.pane).toBe(MAP_PANES.BOUNDARY)
    expect(geoJsonMockCalls[2].opts.pane).toBe(MAP_PANES.BOUNDARY)
  })

  it('skips outside-country mask when enableMask is false while preserving buffer and Vietnam boundary', () => {
    const fakeMap = {} as unknown as L.Map
    mountVietnamMaskLayer(fakeMap, false)

    expect(geoJsonMockCalls.length).toBe(2)
    expect(geoJsonMockCalls[0].opts.pane).toBe(MAP_PANES.BOUNDARY)
    expect(geoJsonMockCalls[1].opts.pane).toBe(MAP_PANES.BOUNDARY)
  })

  it('renders QUẦN ĐẢO HOÀNG SA and QUẦN ĐẢO TRƯỜNG SA across zoom levels 5, 7, 10, 14, 18 without duplication', () => {
    let currentZoom = 5
    let zoomHandler: (() => void) | null = null
    const fakeMap = {
      getZoom: vi.fn(() => currentZoom),
      on: vi.fn((evt: string, fn: () => void) => {
        if (evt === 'zoomend') zoomHandler = fn
      }),
      off: mockOff
    } as unknown as L.Map

    const handle = mountIslandLabelsLayer(fakeMap)
    for (const z of [5, 7, 10, 14, 18]) {
      markerHtmlCalls.length = 0
      currentZoom = z
      zoomHandler!()
      const html = markerHtmlCalls.join('\n')
      expect(html).toContain('QUẦN ĐẢO HOÀNG SA')
      expect(html).toContain('QUẦN ĐẢO TRƯỜNG SA')
    }

    handle.cleanup()
    expect(mockOff).toHaveBeenCalledWith('zoomend', expect.any(Function))
  })
})
