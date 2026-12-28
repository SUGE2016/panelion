// Old CE bundles call Vuex.mapState without a parent Vue instance. Give the
// selector a snapshot of this instance's properties only, never the app store.
export function widgetVuex(Vuex) {
  return {
    ...Vuex,
    mapState(...args) {
      const fields = Vuex.mapState(...args);
      for (const name of Object.keys(fields)) {
        const select = fields[name];
        fields[name] = function () {
          if (this.$store) return select.call(this);
          const id = this.id;
          const host = window.widgetHost;
          const own = id && host && host.getProperties(id);
          const widgets = { pageDataProperties: own ? { [id]: own } : {}, editorLive: false, pageList: [] };
          const scope = Object.create(this, { $store: { value: { state: { widgets } } } });
          return select.call(scope);
        };
      }
      return fields;
    },
  };
}
