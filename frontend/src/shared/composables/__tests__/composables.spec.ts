import { describe, it, expect, vi } from 'vitest'
import { defineComponent } from 'vue'
import { mount } from '@vue/test-utils'
import axios from 'axios'
import { useLayoutWidth } from '../useLayoutWidth'
import { useCountdown } from '../useCountdown'
import { useAsyncMutation } from '../useAsyncMutation'
import { useCancelableQuery } from '../useCancelableQuery'

describe('useLayoutWidth Composable', () => {
  it('has mode value and containerClass', () => {
    const { mode, containerClass } = useLayoutWidth()
    expect(['narrow', 'normal', 'wide']).toContain(mode.value)
    expect(containerClass.value).toBeDefined()
  })

  it('updates to narrow mode', () => {
    const { mode, containerClass, setMode } = useLayoutWidth()
    setMode('narrow')
    expect(mode.value).toBe('narrow')
    expect(containerClass.value).toContain('max-w-5xl')
  })

  it('updates to wide mode', () => {
    const { mode, containerClass, setMode } = useLayoutWidth()
    setMode('wide')
    expect(mode.value).toBe('wide')
    expect(containerClass.value).toContain('max-w-none')
  })

  it('updates to normal mode', () => {
    const { mode, containerClass, setMode } = useLayoutWidth()
    setMode('normal')
    expect(mode.value).toBe('normal')
    expect(containerClass.value).toContain('max-w-7xl')
  })
})

describe('useCountdown Composable', () => {
  it('formats remaining time correctly into mm:ss', () => {
    const { formattedTime, start, stop } = useCountdown()
    const target = new Date(Date.now() + 65 * 1000).toISOString()
    start(target)
    expect(formattedTime.value).toBe('01:05')
    stop()
  })
})

describe('useAsyncMutation Composable', () => {
  it('executes mutation, toggles isSubmitting, and returns result', async () => {
    let resolveMutation!: (value: string) => void
    const mutationFn = vi.fn(
      (_payload: { id: number }) =>
        new Promise<string>((resolve) => {
          resolveMutation = resolve
        })
    )

    const { isSubmitting, error, execute } = useAsyncMutation(mutationFn)
    expect(isSubmitting.value).toBe(false)
    expect(error.value).toBeNull()

    const pending = execute({ id: 42 })
    expect(isSubmitting.value).toBe(true)
    expect(mutationFn).toHaveBeenCalledWith({ id: 42 })

    resolveMutation('OK-42')
    const result = await pending
    expect(result).toBe('OK-42')
    expect(isSubmitting.value).toBe(false)
    expect(error.value).toBeNull()
  })

  it('prevents double-submit while a mutation is already in-flight', async () => {
    let resolveMutation!: (value: string) => void
    const mutationFn = vi.fn(
      () =>
        new Promise<string>((resolve) => {
          resolveMutation = resolve
        })
    )

    const { isSubmitting, execute } = useAsyncMutation(mutationFn)
    const first = execute(undefined)
    expect(isSubmitting.value).toBe(true)

    await expect(execute(undefined)).rejects.toThrow(
      'Thao tác đang được xử lý, vui lòng không bấm liên tục'
    )
    expect(mutationFn).toHaveBeenCalledTimes(1)

    resolveMutation('DONE')
    await first
    expect(isSubmitting.value).toBe(false)
  })

  it('captures errors, resets isSubmitting, and clears error on subsequent success', async () => {
    const mutationFn = vi
      .fn<(_: string) => Promise<string>>()
      .mockRejectedValueOnce('NETWORK_DOWN')
      .mockResolvedValueOnce('RECOVERED')

    const { isSubmitting, error, execute } = useAsyncMutation(mutationFn)

    await expect(execute('attempt-1')).rejects.toBe('NETWORK_DOWN')
    expect(isSubmitting.value).toBe(false)
    expect(error.value).toBeInstanceOf(Error)
    expect(error.value?.message).toBe('NETWORK_DOWN')

    const res = await execute('attempt-2')
    expect(res).toBe('RECOVERED')
    expect(error.value).toBeNull()
    expect(isSubmitting.value).toBe(false)
  })
})

describe('useCancelableQuery Composable', () => {
  it('passes AbortSignal, updates data & loading state on success', async () => {
    let receivedSignal: AbortSignal | undefined
    const queryFn = vi.fn(async (keyword: string, signal: AbortSignal) => {
      receivedSignal = signal
      return [`trip-${keyword}`]
    })

    const { data, isLoading, error, execute } = useCancelableQuery(queryFn)
    expect(isLoading.value).toBe(false)

    const result = await execute('hanoi')
    expect(result).toEqual(['trip-hanoi'])
    expect(data.value).toEqual(['trip-hanoi'])
    expect(error.value).toBeNull()
    expect(isLoading.value).toBe(false)
    expect(receivedSignal).toBeInstanceOf(AbortSignal)
    expect(receivedSignal?.aborted).toBe(false)
  })

  it('aborts superseded request and enforces latest-request-wins against stale responses', async () => {
    const signals: AbortSignal[] = []
    const resolvers: Array<(val: string) => void> = []

    const queryFn = vi.fn(
      (_params: string, signal: AbortSignal) =>
        new Promise<string>((resolve) => {
          signals.push(signal)
          resolvers.push(resolve)
        })
    )

    const { data, isLoading, execute } = useCancelableQuery(queryFn)

    const firstPromise = execute('first')
    expect(isLoading.value).toBe(true)
    expect(signals[0].aborted).toBe(false)

    // Launch second request while first is still pending -> first signal must be aborted
    const secondPromise = execute('second')
    expect(signals[0].aborted).toBe(true)
    expect(signals[1].aborted).toBe(false)

    // Second resolves first
    resolvers[1]('RESULT_SECOND')
    const secondResult = await secondPromise
    expect(secondResult).toBe('RESULT_SECOND')
    expect(data.value).toBe('RESULT_SECOND')
    expect(isLoading.value).toBe(false)

    // Stale first resolves later -> must be ignored and return null
    resolvers[0]('STALE_FIRST')
    const firstResult = await firstPromise
    expect(firstResult).toBeNull()
    expect(data.value).toBe('RESULT_SECOND')
  })

  it('handles manual cancel() cleanly without setting error or hanging isLoading', async () => {
    let capturedSignal!: AbortSignal
    const queryFn = vi.fn(
      (_params: string, signal: AbortSignal) =>
        new Promise<string>((_resolve, reject) => {
          capturedSignal = signal
          signal.addEventListener('abort', () => {
            reject(new axios.CanceledError('Request canceled'))
          })
        })
    )

    const { data, isLoading, error, execute, cancel } = useCancelableQuery(queryFn)
    data.value = 'EXISTING_DATA'

    const pending = execute('search')
    expect(isLoading.value).toBe(true)

    cancel()
    expect(capturedSignal.aborted).toBe(true)

    const result = await pending
    expect(result).toBeNull()
    expect(error.value).toBeNull()
    expect(isLoading.value).toBe(false)
    expect(data.value).toBe('EXISTING_DATA')
  })

  it('captures and rethrows non-cancellation errors for active requests', async () => {
    const queryFn = vi.fn(async () => {
      throw new Error('500 Server Error')
    })

    const { error, isLoading, execute } = useCancelableQuery(queryFn)

    await expect(execute('bad')).rejects.toThrow('500 Server Error')
    expect(error.value?.message).toBe('500 Server Error')
    expect(isLoading.value).toBe(false)
  })

  it('ignores stale 500 errors from superseded requests without throwing or overwriting active state', async () => {
    const rejectors: Array<(reason?: unknown) => void> = []
    const resolvers: Array<(val: string) => void> = []

    const queryFn = vi.fn(
      (_params: string, _signal: AbortSignal) =>
        new Promise<string>((resolve, reject) => {
          resolvers.push(resolve)
          rejectors.push(reject)
        })
    )

    const { data, error, isLoading, execute } = useCancelableQuery(queryFn)

    const firstPromise = execute('first-req')
    const secondPromise = execute('second-req')

    // Request #2 completes successfully first
    resolvers[1]('RESULT_FROM_REQ_2')
    const secondResult = await secondPromise
    expect(secondResult).toBe('RESULT_FROM_REQ_2')
    expect(data.value).toBe('RESULT_FROM_REQ_2')
    expect(error.value).toBeNull()
    expect(isLoading.value).toBe(false)

    // Stale request #1 fails late with HTTP 500 -> must NOT throw and must NOT overwrite data or error
    rejectors[0](new Error('500 Internal Server Error'))
    const firstResult = await firstPromise
    expect(firstResult).toBeNull()
    expect(error.value).toBeNull()
    expect(data.value).toBe('RESULT_FROM_REQ_2')
    expect(isLoading.value).toBe(false)
  })

  it('automatically aborts in-flight request when host component unmounts', () => {
    let capturedSignal!: AbortSignal
    const queryFn = vi.fn(
      (_params: string, signal: AbortSignal) =>
        new Promise<string>(() => {
          capturedSignal = signal
        })
    )

    const TestHost = defineComponent({
      setup() {
        const { execute } = useCancelableQuery(queryFn)
        execute('pending-on-unmount')
        return {}
      },
      template: '<div />',
    })

    const wrapper = mount(TestHost)
    expect(capturedSignal.aborted).toBe(false)

    wrapper.unmount()
    expect(capturedSignal.aborted).toBe(true)
  })
})
