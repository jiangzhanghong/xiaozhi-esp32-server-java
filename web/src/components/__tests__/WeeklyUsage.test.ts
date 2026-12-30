import { flushPromises, mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'
import WeeklyUsage from '../WeeklyUsage.vue'

const usage = vi.hoisted(() => vi.fn())
vi.mock('@/services/message', () => ({ queryWeeklyUsage: usage }))

describe('WeeklyUsage', () => {
  it('distinguishes missing measurements and a reported zero', async () => {
    usage.mockResolvedValue({ code: 200, data: [
      { date: '2026-12-28', messages: 0, activeDevices: 0, tokens: null, firstTokenMs: null },
      { date: '2026-12-29', messages: 5, activeDevices: 2, tokens: 84, firstTokenMs: 0 },
    ] })
    const wrapper = mount(WeeklyUsage, { global: { stubs: {
      ACard: { template: '<div><slot /></div>' }, AProgress: true, AAlert: true,
    } } })
    await flushPromises()
    const days = wrapper.findAll('.day')
    expect(days[0]?.text()).toContain('Token —')
    expect(days[1]?.text()).toContain('Token 84')
    expect(days[1]?.text()).toContain('0 ms')
  })
})
