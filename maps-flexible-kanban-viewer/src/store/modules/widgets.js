export default {
  state: {
    pageDataControls: {},//存储头部功能组件属性
    pageDataProperties: {},//存储widget属性数据
    pageEvent: {},//存储页面所有enent事件
    themeList: [],//存储主题数据
    virtualRouterList: [],//存储App虚拟路由数据
  },
  mutations: {
    SET_PAGE_DATAAll(state, data) {
      state.pageDataControls = data;
    },
    SET_PAGE_DATAPROPERTIES(state, data) {
      state.pageDataProperties = data;
    },
    SET_PAGE_EVENT(state, data) {
      state.pageEvent = data;
    },
    SET_THEME_LIST(state, data) {
      state.themeList = data
    },
    SET_VIRTUALROUTER_LIST(state, data) {
      state.virtualRouterList = data
    },
  },
}
