import { Capacitor, CapacitorHttp } from '@capacitor/core'

const isNativeApp = Capacitor.isNativePlatform()
const browserApiBase = typeof window === 'undefined' ? '' : `${window.location.protocol}//${window.location.hostname}:8080`
// For emulator development, use adb reverse tcp:8080 tcp:8080.
// Set VITE_API_BASE_URL to a reachable HTTPS API for production/device builds.
const nativeApiBase = isNativeApp ? 'http://localhost:8080' : browserApiBase
export const API_BASE = (import.meta.env.VITE_API_BASE_URL || nativeApiBase).replace(/\/$/, '')

export async function apiRequest(path, options = {}) {
  // The native reminder registration shares Capacitor's Android cookie manager.
  // This also keeps the session usable when the LAN host differs from the WebView origin.
  if (Capacitor.getPlatform() === 'android') {
    const response = await CapacitorHttp.request({
      url: `${API_BASE}${path}`,
      method: options.method || 'GET',
      headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
      data: options.body ? JSON.parse(options.body) : undefined,
      disableRedirects: true,
      connectTimeout: 8000,
      readTimeout: path.startsWith('/api/v1/ai/') ? 90000 : 15000,
    })
    if (response.status < 200 || response.status >= 300) {
      const error = new Error(response.data?.message || `请求失败 (${response.status})`)
      error.status = response.status
      throw error
    }
    return response.status === 204 ? null : response.data
  }
  const response = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
    credentials: 'include',
  })
  if (!response.ok) {
    const error = await response.json().catch(() => ({}))
    throw new Error(error.message || `请求失败 (${response.status})`)
  }
  if (response.status === 204) return null
  return response.json()
}
