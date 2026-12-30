import { mount, flushPromises } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'
import ChatKnowledge from '../ChatKnowledge.vue'

const http = vi.hoisted(() => ({
  getList: vi.fn(),
  postMultipart: vi.fn(),
  delete: vi.fn(),
}))
vi.mock('@/services/request', () => ({ http }))
vi.mock('@/store/user', () => ({ useUserStore: () => ({ hasPermission: () => true }) }))
vi.mock('@/composables/useConfirm', () => ({
  useConfirm: () => ({ confirmDelete: (onOk: () => Promise<void>) => onOk() }),
}))

describe('ChatKnowledge', () => {
  it('loads only when opened and modifies the current role without rounding long ids', async () => {
    const id = '9007199254740993'
    const fact = { messageId: id, text: '小红是我的姐姐', edge: { from: '我', relation: '姐姐', to: '小红' } }
    http.getList.mockResolvedValueOnce({ code: 200, data: [{ documentId: id, name: '指南.md' }] })
      .mockResolvedValueOnce({ code: 200, data: [fact] })
    http.delete.mockResolvedValue({ code: 200, data: 1 })
    const box = { template: '<div><slot /></div>' }
    const wrapper = mount(ChatKnowledge, {
      props: { roleId: 9 },
      global: {
        stubs: {
          'a-button': { template: '<button><slot /></button>' },
          'a-spin': box, 'a-alert': true, 'a-drawer': box, 'a-flex': box,
        },
      },
    })
    expect(http.getList).not.toHaveBeenCalled()
    await wrapper.get('button').trigger('click')
    await flushPromises()
    expect(http.getList).toHaveBeenCalledWith('/memory/9/facts', { before: undefined })
    expect(wrapper.text()).toContain('我 → 姐姐 → 小红')
    expect(wrapper.text()).toContain('指南.md')
    for (const key of ['chat.forget', 'common.delete']) {
      await wrapper.findAll('button').find(b => b.text() === key)!.trigger('click')
      await flushPromises()
    }
    expect(http.delete).toHaveBeenCalledWith('/memory/9/facts/' + id)
    expect(http.delete).toHaveBeenCalledWith('/memory/9/documents/' + id)
    expect(wrapper.text()).not.toContain('指南.md')
    expect(wrapper.text()).not.toContain('小红')
    const file = new File(['hello'], 'manual.txt')
    const input = wrapper.get('input')
    Object.defineProperty(input.element, 'files', { value: [file] })
    http.postMultipart.mockResolvedValue({ code: 200 })
    http.getList.mockResolvedValue({ code: 200, data: [{ documentId: '2', name: file.name }] })
    await input.trigger('change')
    await flushPromises()
    expect(http.postMultipart).toHaveBeenCalledWith('/memory/9/documents', expect.any(FormData))
    expect(http.postMultipart.mock.calls[0]?.[1].get('file')).toBe(file)
    expect(wrapper.text()).toContain('manual.txt')
    wrapper.unmount()
  })
})
