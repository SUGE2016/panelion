import { reactive, shallowReactive, toRefs } from 'vue'

export interface PageState {
  pageNum: number
  pageSize: number
  total: number
}
export interface TableResponse<T> {
  result?: T[]
  data?: T[]
  count?: number
  total?: number
}
export interface UseTableOptions<T> {
  fetchApi: (params: Record<string, unknown>) => Promise<TableResponse<T>>
  initParam?: Record<string, unknown>
  immediate?: boolean
  dataCallback?: (data: TableResponse<T>) => T[]
}

export function useTable<T = Record<string, unknown>>(options: UseTableOptions<T>) {
  const { fetchApi, initParam = {}, immediate = true, dataCallback } = options
  const state = shallowReactive({
    tableData: [] as T[],
    pageable: reactive<PageState>({ pageNum: 1, pageSize: 50, total: 0 }),
    loading: false,
    searchParam: reactive({ ...initParam }),
    initSearchParam: { ...initParam },
    totalParam: {} as Record<string, unknown>,
  })
  let version = 0

  const getTableList = async () => {
    const requestVersion = ++version
    state.loading = true
    state.totalParam = { ...state.initSearchParam, ...state.searchParam }
    try {
      const response = await fetchApi({
        ...state.totalParam,
        pageNo: state.pageable.pageNum,
        pageSize: state.pageable.pageSize,
      })
      if (requestVersion !== version) return
      const data = dataCallback ? dataCallback(response) : (response.result ?? response.data ?? [])
      const total = response.count ?? response.total ?? 0
      state.tableData = Array.isArray(data) ? data : []
      state.pageable.total = Number.isFinite(total) ? Math.max(0, total) : 0
    } catch (error) {
      if (requestVersion !== version) return
      console.error('Fetch table list failed:', error)
      state.tableData = []
      state.pageable.total = 0
    } finally {
      if (requestVersion === version) state.loading = false
    }
  }
  const search = () => {
    state.pageable.pageNum = 1
    return getTableList()
  }
  const reset = () => {
    state.searchParam = reactive({ ...state.initSearchParam })
    return search()
  }
  const handleSizeChange = (value: number) => {
    state.pageable.pageSize = value
    return search()
  }
  const handleCurrentChange = (value: number) => {
    state.pageable.pageNum = value
    return getTableList()
  }
  const refresh = () => getTableList()
  if (immediate) void getTableList()
  return {
    ...toRefs(state),
    getTableList,
    search,
    reset,
    handleSizeChange,
    handleCurrentChange,
    refresh,
  }
}
