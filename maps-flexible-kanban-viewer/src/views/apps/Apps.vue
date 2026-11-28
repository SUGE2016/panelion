<template>
  <div class="appManagement">
    <div class="app-body">
      <div class="top">
        <div class="right apps-toolbar">
          <el-input class="search_map" v-model="appname" prefix-icon="el-icon-search" :placeholder="$t('searchApps')"
            @change="serachbyappname">
          </el-input>
          <button type="button" class="apps-import" @click="$refs.pkg.click()">{{ $t("appImport") }}</button>
          <input ref="pkg" type="file" accept=".zip,application/zip" class="apps-import-file" @change="onImport">
        </div>
      </div>
      <div class="map_list" v-loading="apploading" @scroll="onListScroll">
        <div v-if="!apploading && appList.length == 0" class="null">{{ $t('emptyApps') }}</div>
        <FlexCard v-else ref="flex_card" :appList="appList" @goAppInfo="goAppInfo" @togglePin="onTogglePin"></FlexCard>
      </div>
    </div>
  </div>
</template>

<script>
import { mapMutations } from "vuex";
import FlexCard from "../other/FlexCard.vue";
import { sortPinnedApps } from "../../util/pinnedApps";
import { setPageId, appPath } from "../../util/pageSession";
export default {
  name: "Apps",
  components: { FlexCard },
  props: ["mapMsg"],
  data() {
    return {
      appname: null, //app搜索字段
      apploading: false, //页面loading
      loadingMore: false,
      finished: false,
      appList: [], //页面的数量
      pagedata: {
        page: 0,
        size: 24,
      },
      currentaddId: null,
      searchDebounce: null, //搜索
      // 编辑地图
    };
  },
  mounted() {
    if (localStorage.getItem("selectAppInfo")) {
      this.selectAppInfo = JSON.parse(localStorage.getItem("selectAppInfo"));
      let appNav = document.getElementById("nav");
      appNav.style.display = "flex";
    }
    /* App 是否显示头部菜单 结束*/
  },
  methods: {
    ...mapMutations([
      "SET_VIRTUALROUTER_LIST",
    ]),
    // 点击某个app
    goAppInfo(appdata) {
      const selectAppInfo = Object.assign({ id: appdata.id, name: appdata.name }, appdata.stats);
      localStorage.setItem("selectAppInfo", JSON.stringify(selectAppInfo));
      // 默认页是 App 级配置（homeUrl），浏览器端不另存一份覆盖
      const pageId = appdata.homeUrl;
      setPageId(pageId);
      this.SET_VIRTUALROUTER_LIST([]);
      this.$router.push({ path: pageId ? appPath(pageId) : "/app" });
    },
    onTogglePin() {
      this.appList = sortPinnedApps(this.appList);
    },
    // 根据名字搜索page
    serachbyappname() {
      this.init(this.appname);
    },
    onImport(e) {
      const file = e.target.files && e.target.files[0];
      e.target.value = "";
      if (!file) return;
      const data = new FormData();
      data.append("file", file);
      this.apploading = true;
      this.$api.importAppPackage(data).then(
        (res) => {
          this.apploading = false;
          if (res && res.code == 0) this.init(this.appname);
          else if (this.$Message) this.$Message.error(this.$t("appImportFail"));
        },
        () => {
          this.apploading = false;
          if (this.$Message) this.$Message.error(this.$t("appImportFail"));
        }
      );
    },
    onListScroll(e) {
      const el = e.currentTarget;
      if (!el) return;
      if (el.scrollTop + el.clientHeight >= el.scrollHeight - 80) this.loadMore();
    },
    fillIfShort() {
      this.$nextTick(() => {
        if (this.finished || this.apploading || this.loadingMore) return;
        const el = this.$el && this.$el.querySelector(".map_list");
        if (el && el.scrollHeight <= el.clientHeight + 8) this.loadMore();
      });
    },
    loadMore() {
      if (this.apploading || this.loadingMore || this.finished) return;
      this.loadingMore = true;
      this.pagedata.page += 1;
      this.fetchApps(false, this.appname);
    },
    init(name) {
      this.pagedata.page = 0;
      this.finished = false;
      this.fetchApps(true, name);
    },
    fetchApps(replace, name) {
      if (replace) this.apploading = true;
      else this.loadingMore = true;
      this.$api
        .getAppList({
          page: this.pagedata.page,
          size: this.pagedata.size,
          name: name,
          isRelease: true,
          type: 1,
        })
        .then(
          (res) => {
            this.apploading = false;
            this.loadingMore = false;
            if (res.code != 0) {
              if (!replace) this.pagedata.page -= 1;
              return;
            }
            const rows = Array.isArray(res.result) ? res.result : [];
            let added = rows.length;
            if (replace) {
              this.appList = sortPinnedApps(rows);
            } else {
              const seen = {};
              this.appList.forEach((item) => {
                seen[String(item.id)] = true;
              });
              const extra = rows.filter((item) => !seen[String(item.id)]);
              added = extra.length;
              if (extra.length) this.appList = sortPinnedApps(this.appList.concat(extra));
            }
            const count = Number(res.count);
            if (!replace && added === 0 && Number.isFinite(count) && this.appList.length < count) {
              this.fetchAppsRemainder(name, count);
              return;
            }
            this.finished =
              added === 0 ||
              rows.length < this.pagedata.size ||
              (Number.isFinite(count) && this.appList.length >= count);
            this.fillIfShort();
          },
          () => {
            this.apploading = false;
            this.loadingMore = false;
            if (!replace) this.pagedata.page -= 1;
            if (replace) this.appList = [];
          }
        );
    },
    fetchAppsRemainder(name, count) {
      this.loadingMore = true;
      this.$api
        .getAppList({
          page: 0,
          size: Math.max(count, 1),
          name: name,
          isRelease: true,
          type: 1,
        })
        .then(
          (res) => {
            this.loadingMore = false;
            const rows = res && res.code == 0 && Array.isArray(res.result) ? res.result : [];
            const seen = {};
            this.appList.forEach((item) => {
              seen[String(item.id)] = true;
            });
            const extra = rows.filter((item) => !seen[String(item.id)]);
            if (extra.length) this.appList = sortPinnedApps(this.appList.concat(extra));
            this.finished = true;
          },
          () => {
            this.loadingMore = false;
            this.finished = true;
          }
        );
    },
    // 设置 localStorage 内容
    setStorageArea() {
      var areaAuthority = localStorage.getItem("areaAuthority");
      if (areaAuthority) {
      } else {
        areaAuthority = [];
        localStorage.setItem("areaAuthority", areaAuthority);
      }

      var arr = [];
      this.areaList.forEach((element) => {
        arr.push(element.id);
      });
      localStorage.setItem("areaAuthority", JSON.stringify(arr));
    },
  },
  created() {
    this.init();
    this.searchDebounce = this.$_utils.debounce(this.serachbyappname, 500);
  },
  watch: {
    appname: {
      handler() {
        this.searchDebounce();
      },
      deep: true,
    },
  },
};
</script>
