export default {
  state: {
    viewConfig: {//任务日程甘特图用到
      headerLogo: "",
      version: "",
      title: "",
      tip: "",
      loginBackground: "",
      loginLogo: "",
      webBackground: "",
      unit: ""
    },
    machineStateConfig: {//机台看板中
      0: "运行",
      1: "空闲",
      2: "换型中",
      3: "堵塞",
      4: "待换型",
      5: "开始换型",
      6: "换型结束",
      7: "停机"
    },
    productColor: {},//机台看板中的产品颜色
    config_2021: {},
  },
  mutations: {},
  getters: {
    getMachineStatus: (state) => (S) => {
      return state.machineStateConfig[S];
    }
  }
}