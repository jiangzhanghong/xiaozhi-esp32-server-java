import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import DeviceStatusCard from '../DeviceStatusCard.vue'

const api = vi.hoisted(() => ({ diagnoseDevice: vi.fn(), notifyDevice: vi.fn() }))
vi.mock('@/services/device', () => api)
vi.mock('@/store/user', () => ({ useUserStore: () => ({ hasPermission: () => true }) }))

describe('DeviceStatusCard', () => {
  beforeEach(() => {
    api.diagnoseDevice.mockReset()
    api.notifyDevice.mockReset()
  })

  function mountCard(device = {
    deviceId: '02:11:22:33:44:55', roleId: 1, roleName: '助手', state: '1', deviceName: '客厅',
  }) {
    const box = { template: '<div><slot name="extra" /><slot /></div>' }
    return mount(DeviceStatusCard, {
      props: { device },
      global: {
        stubs: {
          'a-card': box, 'a-tag': { template: '<span><slot /></span>' },
          'a-space': { template: '<div><slot /></div>' },
          'a-button': { template: '<button><slot /></button>' },
          'a-alert': { props: ['message'], template: '<div class="hint">{{ message }}</div>' },
          'a-modal': {
            props: ['open'], emits: ['ok', 'update:open'],
            template: '<div v-if="open" class="modal"><slot /><button class="ok" @click="$emit(\'ok\')">ok</button></div>',
          },
          'a-textarea': {
            props: ['value'], emits: ['update:value'],
            template: '<textarea :value="value" @input="$emit(\'update:value\', $event.target.value)" />',
          },
        },
      },
    })
  }

  it('shows actionable hints for the current device state', async () => {
    const wrapper = mountCard()
    api.diagnoseDevice.mockResolvedValueOnce({ code: 200, data: {
      state: '1', roleBound: true, dialogueRegistered: false, tokenRequired: true, deviceKeyConfigured: true,
    } })
    await wrapper.findAll('button').find(b => b.text() === 'dashboard.check')!.trigger('click')
    await flushPromises()
    expect(api.diagnoseDevice).toHaveBeenCalledWith('02:11:22:33:44:55')
    expect(wrapper.get('.hint').text()).toBe('dashboard.noDialogue')

    api.diagnoseDevice.mockResolvedValueOnce({ code: 200, data: {
      state: '1', roleBound: true, dialogueRegistered: true, tokenRequired: true, deviceKeyConfigured: true,
    } })
    await wrapper.findAll('button').find(b => b.text() === 'dashboard.check')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('.hint').text()).toBe('dashboard.healthy')

    api.diagnoseDevice.mockResolvedValueOnce({ code: 200, data: {
      state: '1', roleBound: true, dialogueRegistered: true, tokenRequired: true, deviceKeyConfigured: false,
    } })
    await wrapper.findAll('button').find(b => b.text() === 'dashboard.check')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('.hint').text()).toBe('dashboard.noToken')
    expect(wrapper.text()).not.toContain('dashboard.broadcast')
  })

  it('queues a broadcast only for an owned, token-checked device with text', async () => {
    const wrapper = mountCard()
    api.notifyDevice.mockResolvedValue({ code: 200 })
    await wrapper.findAll('button').find(b => b.text() === 'dashboard.broadcast')!.trigger('click')
    await wrapper.get('textarea').setValue('喝水时间到了')
    await wrapper.get('.ok').trigger('click')
    await flushPromises()
    expect(api.notifyDevice).toHaveBeenCalledWith('02:11:22:33:44:55', '喝水时间到了')
  })
})
