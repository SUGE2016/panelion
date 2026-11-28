import { beforeEach, describe, expect, it, vi } from 'vitest'
import { shallowMount, flushPromises } from '@vue/test-utils'
import WidgetManagement from '../src/views/flexible-kanban/WidgetManagement.vue'
import WidgetGroup from '../src/views/flexible-kanban/WidgetGroup.vue'

const api = vi.hoisted(() => ({ widgets: vi.fn(), groups: vi.fn() }))
vi.mock('@/service/api/flexibleKanban', () => ({
  getWidgetListApi: api.widgets,
  getWidgetGroupListApi: api.groups,
  getWidgetImageSrcApi: vi.fn(),
}))
vi.mock('vue-i18n', () => ({ useI18n: () => ({ t: (key: string) => key }) }))

interface ListState {
  fetchData: () => Promise<void>
  tableData: Array<{ name: string }>
  loading: boolean
}

describe.each([
  ['widgets', WidgetManagement, api.widgets],
  ['groups', WidgetGroup, api.groups],
] as const)('%s list request ordering', (_name, component, fetchApi) => {
  beforeEach(() => {
    api.widgets.mockReset().mockResolvedValue({ result: [], count: 0 })
    api.groups.mockReset().mockResolvedValue({ result: [], count: 0 })
  })

  it.each([false, true])('ignores an obsolete request (failure=%s)', async fails => {
    const wrapper = shallowMount(component, {
      global: { directives: { loading: () => {} }, config: { warnHandler: () => {} } },
    })
    await flushPromises()
    const state = wrapper.vm as unknown as ListState
    let resolve!: (value: unknown) => void
    let reject!: (reason: Error) => void
    fetchApi.mockReturnValueOnce(
      new Promise((yes, no) => {
        resolve = yes
        reject = no
      })
    )
    const stale = state.fetchData()
    fetchApi.mockResolvedValueOnce({ result: [{ name: 'current' }], count: 1 })
    await state.fetchData()
    if (fails) reject(new Error('obsolete failure'))
    else resolve({ result: [{ name: 'stale' }], count: 1 })
    await stale
    expect(state.tableData).toEqual([{ name: 'current' }])
    expect(state.loading).toBe(false)
    wrapper.unmount()
  })
})
