import { Capacitor, registerPlugin } from '@capacitor/core'
import { onMounted, onUnmounted, ref } from 'vue'
import { apiRequest } from './api'

export const onAndroid = Capacitor.getPlatform() === 'android'
const phone = registerPlugin('ExpiryNotifications')

export function usePhoneReminders(account) {
  const device = ref({})
  const busy = ref(false)
  const message = ref('')
  const problem = ref('')
  const dailyOpen = ref(false)
  const dailyRows = ref([])
  const dailyLoading = ref(false)
  const dailyError = ref('')
  let pendingOpen = false
  let listener
  let request = 0

  async function readStatus() {
    const userId = account.value?.id
    if (!onAndroid || !userId) return
    try {
      const status = await phone.status({ userId })
      if (account.value?.id === userId) device.value = status
    } catch { problem.value = '无法读取通知状态，请更新安装包。' }
  }

  async function syncPhone(explicit = false, pause = false) {
    const userId = account.value?.id
    if (!onAndroid || !userId) return
    try {
      const result = await phone.sync({ userId, explicit, pause })
      if (account.value?.id !== userId) return
      device.value = result
      problem.value = ''
      if (explicit && !result.bound) problem.value = '请在系统设置中允许临期通知后重试。'
    } catch (error) {
      if (account.value?.id === userId) {
        problem.value = error.message || '手机提醒同步失败，请重试。'
        await readStatus()
      }
    }
  }

  async function action(kind) {
    if (busy.value || !onAndroid) return
    busy.value = true
    message.value = problem.value = ''
    try {
      if (kind === 'enable') {
        const permission = await phone.authorize()
        if (permission.allowed) await syncPhone(true)
        else problem.value = '未获通知权限，可在系统设置中开启。'
      } else if (kind === 'settings') await phone.openSettings()
      else if (kind === 'disable') await phone.disable()
      else if (kind === 'preview') {
        await phone.preview()
        message.value = '测试通知已发出，请查看系统通知栏。'
      } else if (kind === 'sync') await syncPhone()
    } catch (error) { problem.value = error.message || '操作失败，请重试。' }
    finally {
      await readStatus()
      busy.value = false
    }
  }

  async function openToday() {
    if (!account.value) { pendingOpen = true; return }
    pendingOpen = false
    const version = ++request
    dailyOpen.value = dailyLoading.value = true
    dailyError.value = ''
    dailyRows.value = []
    try {
      const zone = Intl.DateTimeFormat().resolvedOptions().timeZone
      const rows = await apiRequest(`/api/v1/reminder-devices/today?zoneId=${encodeURIComponent(zone)}`)
      if (version === request) dailyRows.value = rows
    } catch (error) {
      if (version === request) dailyError.value = error.status === 401
        ? '登录已过期，请重新登录后查看。'
        : error.message || '暂时无法读取提醒，请检查网络。'
    } finally { if (version === request) dailyLoading.value = false }
  }

  function refreshPhone() {
    if (!onAndroid || !account.value) return
    if (pendingOpen) openToday()
    syncPhone()
  }

  async function resetPhone() {
    if (!onAndroid) return
    request++
    pendingOpen = dailyOpen.value = false
    dailyRows.value = []
    message.value = problem.value = ''
    device.value = {}
    await phone.disable()
  }

  function onVisible() {
    if (document.visibilityState === 'visible') {
      readStatus()
      if (!busy.value) refreshPhone()
    }
  }
  onMounted(() => {
    if (!onAndroid) return
    listener = phone.addListener('openReminders', openToday)
    document.addEventListener('visibilitychange', onVisible)
  })
  onUnmounted(() => {
    listener?.then(handle => handle.remove())
    document.removeEventListener('visibilitychange', onVisible)
  })

  return { device, busy, message, problem, action, readStatus, syncPhone, refreshPhone, resetPhone,
    dailyOpen, dailyRows, dailyLoading, dailyError, openToday }
}
