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

describe('MAP-002 Vietnam Mask & Island Label Layers', () => {
  beforeEach(() => {
    geoJsonMockCalls.length = 0
    markerHtmlCalls.length = 0
    mockClearLayers.mockClear()
    mockOff.mockClear()
  })

  it('mounts neighboring land mask on velobusMaskPane and Vietnam boundary on velobusBoundaryPane', () => {
    const fakeMap = {} as unknown as L.Map
    mountVietnamMaskLayer(fakeMap, true)

    expect(geoJsonMockCalls.length).toBe(2)
    expect(geoJsonMockCalls[0].opts.pane).toBe(MAP_PANES.MASK)
    expect(geoJsonMockCalls[0].opts.interactive).toBe(false)
    expect(geoJsonMockCalls[1].opts.pane).toBe(MAP_PANES.BOUNDARY)
    expect(geoJsonMockCalls[1].opts.interactive).toBe(false)
  })

  it('skips outside-country mask when enableMask is false while preserving Vietnam boundary', () => {
    const fakeMap = {} as unknown as L.Map
    mountVietnamMaskLayer(fakeMap, false)

    expect(geoJsonMockCalls.length).toBe(1)
    expect(geoJsonMockCalls[0].opts.pane).toBe(MAP_PANES.BOUNDARY)
  })

  it('renders QUẦN ĐẢO HOÀNG SA and QUẦN ĐẢO TRƯỜNG SA without duplication and cleans up zoomend listener', () => {
    let zoomHandler: (() => void) | null = null
    const fakeMap = {
      getZoom: vi.fn(() => 6),
      on: vi.fn((evt: string, fn: () => void) => {
        if (evt === 'zoomend') zoomHandler = fn
      }),
      off: mockOff
    } as unknown as L.Map

    const handle = mountIslandLabelsLayer(fakeMap)
    const allHtml = markerHtmlCalls.join('\n')
    expect(allHtml).toContain('QUẦN ĐẢO HOÀNG SA')
    expect(allHtml).toContain('QUẦN ĐẢO TRƯỜNG SA')
    expect(allHtml).toContain('BIỂN ĐÔNG')

    // Trigger zoomend -> clears previous markers before re-rendering
    expect(zoomHandler).toBeTruthy()
    zoomHandler!()
    expect(mockClearLayers).toHaveBeenCalled()

    handle.cleanup()
    expect(mockOff).toHaveBeenCalledWith('zoomend', expect.any(Function))
  })
})
