<template>
  <div class="box">
    <div
      v-for="item in appList"
      :key="item.id"
      class="item"
      @click="goAppInfo(item)"
    >
      <div class="item_text">
        <div class="item-head">
          <p class="aname" :title="item.name">{{ item.name }}</p>
          <button
            type="button"
            class="mapsicon"
            :class="{ 'is-on': isPinned(item) }"
            :title="isPinned(item) ? $t('appUnpin') : $t('appPin')"
            @mousedown.stop
            @click.stop.prevent="togglePin(item)"
          >
            <i class="iconfont icon-tuding"></i>
          </button>
        </div>
        <p class="item-meta">
          <span class="item-status" :class="statusMod(item)">{{ $t(statusKey(item)) }}</span>
          <span v-if="releaseLabel(item)" class="item-ver">{{ releaseLabel(item) }}</span>
        </p>
        <p class="acomment" :class="{ 'is-empty': !item.comment }" :title="item.comment || $t('appNoComment')">
          {{ item.comment || $t('appNoComment') }}
        </p>
      </div>
    </div>
  </div>
</template>

<script>
import { isAppPinned, togglePinnedApp } from "../../util/pinnedApps";

export default {
  name: "FlexCard",
  props: {
    appList: {
      type: Array,
      require: false,
      default: function () {
        return [];
      },
    },
  },
  data() {
    return {
      pinTick: 0,
    };
  },
  methods: {
    goAppInfo(appdata) {
      this.$emit("goAppInfo", appdata);
    },
    isPinned(item) {
      this.pinTick;
      return !!(item && isAppPinned(item.id));
    },
    togglePin(item) {
      if (!item || item.id == null) return;
      togglePinnedApp(item.id);
      this.pinTick += 1;
      this.$emit("togglePin");
    },
    statusKey(item) {
      if (item && item.isNewVersion) return "appStatusUpdate";
      if (item && item.isRelease) return "appStatusOn";
      return "appStatusOff";
    },
    statusMod(item) {
      if (item && item.isNewVersion) return "is-update";
      if (item && item.isRelease) return "is-on";
      return "is-off";
    },
    releaseLabel(item) {
      const n = item && item.releaseVersion;
      if (n == null || n === "") return "";
      const num = Number(n);
      if (!Number.isFinite(num) || num <= 0) return "";
      return "v" + num;
    },
  },
};
</script>

<style scoped lang="scss">
.box {
  box-sizing: border-box;
  padding: 4PX 0 12PX;
  margin: 0;
  width: 100%;
  height: auto;
  display: grid;
  grid-template-columns: repeat(auto-fit, 288PX);
  justify-content: center;
  gap: 16PX;
  align-content: start;
}

.item {
  position: relative;
  cursor: pointer;
  user-select: none;
  display: flex;
  align-self: start;
  width: 288PX;
  height: 132PX;
  min-height: 132PX;
  max-height: 132PX;
  box-sizing: border-box;
  overflow: hidden;
  background: #fff;
  border: 1PX solid #cad5e5;
  box-shadow: none;
}

.item:hover {
  border-color: #183560;
  box-shadow: 0 2PX 8PX rgba(24, 53, 96, 0.12);
}

.item_text {
  box-sizing: border-box;
  padding: 12PX 12PX 10PX;
  width: 100%;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 8PX;
  overflow: hidden;
  text-align: left;
}

.item-head {
  display: flex;
  align-items: center;
  flex: 0 0 28PX;
  height: 28PX;
  gap: 8PX;
}

.aname {
  flex: 1;
  min-width: 0;
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  line-height: 22PX;
  color: #183560;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.mapsicon {
  flex: 0 0 auto;
  width: 28PX;
  height: 28PX;
  padding: 0;
  border: 0;
  background: transparent;
  font-size: 16px;
  line-height: 1;
  color: #dce1e9;
  cursor: pointer;
}

.mapsicon.is-on {
  color: #183560;
}

.item-meta {
  margin: 0;
  display: flex;
  align-items: center;
  gap: 8PX;
  flex: 0 0 22PX;
  height: 22PX;
  overflow: hidden;
}

.item-status {
  display: inline-flex;
  align-items: center;
  height: 22PX;
  padding: 0 8PX;
  font-size: 12px;
  line-height: 22PX;
  font-weight: 500;
  white-space: nowrap;
}

.item-status.is-off {
  background: #eef2f7;
  color: #5a6b82;
}

.item-status.is-on {
  background: #e8f2ff;
  color: #2f6fbd;
}

.item-status.is-update {
  background: #e8faf4;
  color: #0f9d6e;
}

.item-ver {
  font-size: 12px;
  line-height: 18PX;
  color: #9da8b9;
  white-space: nowrap;
}

.acomment {
  margin: 0;
  flex: 0 0 40PX;
  height: 40PX;
  font-size: 14px;
  line-height: 20PX;
  color: #183560;
  overflow: hidden;
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  word-break: break-all;
}

.acomment.is-empty {
  color: #9da8b9;
}

@media (max-width: 360PX) {
  .box {
    grid-template-columns: minmax(0, 1fr);
  }

  .item {
    width: 100%;
  }
}
</style>
