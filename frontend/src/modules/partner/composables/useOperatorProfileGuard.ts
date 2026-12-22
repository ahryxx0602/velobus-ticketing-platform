export function isOperatorNotFoundError(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false
  const e = err as { code?: string; message?: string; response?: { data?: { code?: string; message?: string } } }
  const code = e.response?.data?.code || e.code
  if (code === 'OPERATOR_NOT_FOUND') return true
  const msg = e.response?.data?.message || e.message || ''
  return msg.includes('Operator profile not found')
}
