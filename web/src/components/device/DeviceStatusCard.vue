<template>
  <a-card size="small" :title="device.deviceName || device.deviceId">
    <template #extra>
      <a-tag :color="state === DeviceState.ONLINE ? 'green' : 'default'">
        {{ t(state === DeviceState.ONLINE ? 'dashboard.online' : state === DeviceState.STANDBY ? 'device.standbyStatus' : 'dashboard.offline') }}
      </a-tag>
    </template>
    <div>{{ device.deviceId }} · {{ device.roleName || '—' }} · {{ device.version || '—' }}</div>
    <a-space wrap>
      <a-button size="small" :loading="checking" @click="check">{{ t('dashboard.check') }}</a-button>
      <a-button v-if="canSend" size="small" @click="open = true">{{ t('dashboard.broadcast') }}</a-button>
    </a-space>
    <a-alert v-if="result" :type="result === 'healthy' ? 'success' : 'warning'" :message="t('dashboard.' + result)" />
    <a-modal v-model:open="open" :title="t('dashboard.broadcast')" :confirm-loading="sending"
      :ok-button-props="{ disabled: !text.trim() }" @ok="send">
      <a-textarea v-model:value="text" :maxlength="300" show-count />
    </a-modal>
  </a-card>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { message } from 'ant-design-vue'
import { DeviceState } from '@/constants/enums'
import { diagnoseDevice, notifyDevice, type DeviceDiagnosis } from '@/services/device'
import type { Device } from '@/types/device'
import { useUserStore } from '@/store/user'

const props = defineProps<{ device: Device }>()
const { t } = useI18n()
const user = useUserStore()
const open = ref(false)
const sending = ref(false)
const text = ref('')
const checking = ref(false)
const result = ref('')
const refreshed = ref<DeviceDiagnosis>()
const state = computed(() => (refreshed.value ?? props.device).state)
const canSend = computed(() => user.hasPermission('system:device:api:update') &&
  (refreshed.value ? refreshed.value.roleBound && refreshed.value.deviceKeyConfigured : !!props.device.roleId) && /^([0-9a-f]{2}[:-]){5}[0-9a-f]{2}$/i.test(props.device.deviceId))

async function check() {
  checking.value = true
  try {
    const res = await diagnoseDevice(props.device.deviceId)
    const current = res.code === 200 ? res.data : undefined
    refreshed.value = current
    if (!current) result.value = 'getFailed'
    else if (!current.roleBound) result.value = 'missingRole'
    else if (current.state === DeviceState.STANDBY) result.value = 'standbyHint'
    else if (current.state !== DeviceState.ONLINE) result.value = 'offlineHint'
    else if (!current.dialogueRegistered) result.value = 'noDialogue'
    else if (!current.tokenRequired || !current.deviceKeyConfigured) result.value = 'noToken'
    else result.value = 'healthy'
  } catch {
    result.value = 'getFailed'
  } finally {
    checking.value = false
  }
}

async function send() {
  if (!text.value.trim() || sending.value) return
  sending.value = true
  try {
    const res = await notifyDevice(props.device.deviceId, text.value.trim())
    if (res.code === 200) {
      message.success(t('dashboard.queued'))
      text.value = ''
      open.value = false
    } else message.error(res.message)
  } catch {
    message.error(t('dashboard.sendFailed'))
  } finally {
    sending.value = false
  }
}
</script>

<style scoped>
.ant-space { margin: 10px 0; }
</style>
