// Bind each control to the widget's Vue instance, independently of the host.
const loaders = {
  "el-date-picker": () => import(/* webpackChunkName: "controls-date" */ "./control-date"),
  "el-table": () => import(/* webpackChunkName: "controls-table" */ "./control-table"),
};
window.PanelionControls = {
  async load(name) {
    this[name] = await loaders[name]();
  },
};
