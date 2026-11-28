import Vue from "vue";
import Vuex from "vuex";
import widgets from "./modules/widgets"
import config from "./modules/config"
import pluginPersist from "./pluginPersist"

Vue.use(Vuex);

export default new Vuex.Store({
    state: {
        userInfo: null,
        mapId: ""
    },
    mutations: {
        setMapId(state, mapId) {
            state.mapId = mapId;
        },
        
        setUserInfo(state, userInfo) {
            state.userInfo = userInfo;
        },
        removeUserInfo(state) {
            state.userInfo = null;
        }
    },
    actions: {},
    modules: {
        widgets,
        config,
    },
    //这里使用
//   plugins: [pluginPersist],
});