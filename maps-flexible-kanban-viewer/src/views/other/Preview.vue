<template>
  <div :style="getstylestr(treedata.styles)" :class="{
    heigh: true, previewstyle: treedata.children && treedata.children.length > 0 ? true : false,
  }">
    <template v-if="treedata.children && treedata.children.length > 0">
      <div v-for="divitem in hiddenVirtualPanels(treedata)" :key="'hub-' + divitem.id" class="page-level-hidden">
        <Preview v-if="divitem.children && divitem.children.length" :treedata="divitem" :pagestyle="pagestyle" @init="init" :widgetstate="widgetstate" :MQState="MQState" :MQCount="MQCount" />
        <template v-else>
          <AsyncComponent v-for="(comitem, index) in (divitem.components || [])" :key="comitem.id || index"
            :id="comitem.id" :pageId="divitem.pageId" :ref="comitem.id" :url="comitem.src" :revision="comitem.version"
            :name="comitem.componentName" :listen="comitem.listen" :listenEvent="comitem.listenEvent || comitem.listen" :emits="comitem.emits" :listens="comitem.listens" @init="init" :widgetstate="widgetstate"
            :local-inputs="comitem.localInputs"
            :MQState="MQState" :MQCount="MQCount" />
        </template>
      </div>
      <div v-for="divitem in visibleChildPanels(treedata)" :key="divitem.id"
        :style="getstylestr(divitem.styles, treedata.styles, divitem.extensions)" class="panelstyle">
        <template v-if="divitem.children && divitem.children.length > 0">
          <Preview ref="preview" :treedata="divitem" :pagestyle="pagestyle" @init="init" :widgetstate="widgetstate" :MQState="MQState" :MQCount="MQCount"></Preview>
        </template>
        <template v-else>
          <div class="panel-chrome" :class="panelChromeClass(divitem)" :style="panelChromeStyle(divitem)"></div>
          <div v-if="isEmptyLeaf(divitem)" class="panel-empty" :style="emptyLeafStyle(divitem)">{{ emptyLeafText(divitem) }}</div>
          <div v-for="(comitem, index) in divitem.components" :key="comitem.id || index"
            :style="getstylestr(comitem.styles, divitem.styles, null, comitem.properties, comitem.id)">
            <AsyncComponent :id="comitem.id" :pageId="divitem.pageId" :ref="comitem.id" :url="comitem.src" :revision="comitem.version"
              :name="comitem.componentName" :listen="comitem.listen" :listenEvent="comitem.listenEvent || comitem.listen" :emits="comitem.emits" :listens="comitem.listens" @init="init" :widgetstate="widgetstate"
              :local-inputs="comitem.localInputs"
              :MQState="MQState" :MQCount="MQCount"></AsyncComponent>
          </div>
        </template>
      </div>
    </template>
    <template v-else>
      <div class="panel-chrome" :class="panelChromeClass(treedata)" :style="panelChromeStyle(treedata)"></div>
      <div v-if="isEmptyLeaf(treedata)" class="panel-empty" :style="emptyLeafStyle(treedata)">{{ emptyLeafText(treedata) }}</div>
      <div v-for="(comitem, index) in treedata.components" :key="comitem.id || index"
        :style="getstylestr(comitem.styles, treedata.styles, null, comitem.properties, comitem.id)">
        <AsyncComponent :id="comitem.id" :pageId="treedata.pageId" :ref="comitem.id" :url="comitem.src" :revision="comitem.version"
          :name="comitem.componentName" :listen="comitem.listen" :listenEvent="comitem.listenEvent || comitem.listen" :emits="comitem.emits" :listens="comitem.listens" @init="init" :widgetstate="widgetstate"
          :local-inputs="comitem.localInputs"
          :MQState="MQState" :MQCount="MQCount"></AsyncComponent>
      </div>
    </template>
  </div>
</template>
<script>
import AsyncComponent from "./AsyncComponent.vue";
export default {
  name: "Preview",
  created() { },
  components: { AsyncComponent },
  props: ["treedata", "pagestyle", "widgetstate", "MQState", "MQCount"],
  methods: {
    isVirtualPanel(panel) {
      if (!panel) return false;
      if (panel.extensions && panel.extensions.isVirtual) return true;
      const name = panel.name;
      return name === "虚拟panel" || name === "页面级元件" || name === "后台";
    },
    isEmptyLeaf(panel) {
      if (!panel || (panel.children && panel.children.length)) return false;
      return !(panel.components && panel.components.length);
    },
    emptyPlaceholder(panel) {
      const ext = (panel && panel.extensions) || {};
      return ext.placeholder && typeof ext.placeholder === "object" ? ext.placeholder : {};
    },
    emptyLeafText(panel) {
      const ph = this.emptyPlaceholder(panel);
      if (ph.show === false) return "";
      const custom = ph.text != null ? String(ph.text).trim() : "";
      return custom || (panel && panel.name) || "";
    },
    emptyLeafStyle(panel) {
      const ph = this.emptyPlaceholder(panel);
      const fontSize = Number(ph.fontSize);
      return {
        fontSize: (Number.isFinite(fontSize) && fontSize > 0 ? Math.round(fontSize) : 16) + "px",
        color: ph.color || "#5b6b82",
      };
    },
    panelChromeStyle(panel) {
      const ph = this.emptyPlaceholder(panel);
      return {
        backgroundColor: ph.background || "transparent",
      };
    },
    panelChromeClass(panel) {
      const ph = this.emptyPlaceholder(panel);
      if (ph.showPattern === false) return "";
      const kind = ph.pattern || "hatch";
      return kind === "dots" || kind === "grid" || kind === "hatch" ? "is-pattern-" + kind : "";
    },
    visibleChildPanels(parent) {
      const children = Array.isArray(parent && parent.children) ? parent.children : [];
      return children.filter((child) => !this.isVirtualPanel(child));
    },
    hiddenVirtualPanels(parent) {
      const children = Array.isArray(parent && parent.children) ? parent.children : [];
      return children.filter((child) => this.isVirtualPanel(child));
    },
    recursiveRef(source, id) {
      let result = sourceRef[targetId];
      const findWidgetRef = (panelRefs) => {
        return (
          Array.isArray(panelRefs) &&
          panelRefs.length &&
          panelRefs.find((panelRef) => {
            if (panelRef.$refs[targetId]) result = panelRef.$refs[targetId];
            return (
              panelRef.$refs[targetId] ||
              findWidgetRef(panelRef.$refs.preview || null)
            );
          })
        );
      };
      !result && findWidgetRef(sourceRef.preview || null);
      return result[0].$children[0] || null;
    },
    init(widgetdata, id) {
      this.$emit("init", widgetdata, id);
    },
    eventBus(id, eventName) {
      const ref = this.recursiveRef(this.$refs, id);
      if (ref) {
        ref[eventName]();
      }
    },
    // 获取样式字符串
    getstylestr(styleobj, type, extensions, properties, widgetId) {
      if (!styleobj) return;
      if (type && typeof type === "object" && type.position_mode === "free") {
        const left = styleobj.pos_left !== undefined ? styleobj.pos_left : 0;
        const top = styleobj.pos_top !== undefined ? styleobj.pos_top : 0;
        const width = styleobj.pos_width !== undefined ? styleobj.pos_width : 10;
        const height = styleobj.pos_height !== undefined ? styleobj.pos_height : 10;
        return `position:absolute;left:${left}%;top:${top}%;width:${width}%;height:${height}%;box-sizing:border-box;`;
      }
      let padding = this.pagestyle ? this.pagestyle.padding : 0;
      let stylearr = Object.keys(styleobj);
      const isFreePanel = styleobj.position_mode === "free";
      let stylestr = "";
      stylearr.forEach((item) => {
        if (
          item === "position_mode" ||
          item === "pos_left" ||
          item === "pos_top" ||
          item === "pos_width" ||
          item === "pos_height" ||
          item.indexOf("empty_") === 0
        ) {
          return;
        }
        if (styleobj[item]) {
          // if (item == "width" || item == "height") {
          if (item == "width" || (type && type["overflow"] == "hidden" ? item == 'height' : "")) {
            stylestr = stylestr + item + ":" + styleobj[item] + "%;";
          } else if (item == "border" && styleobj[item]) {
            if (padding) {
              stylestr = stylestr + item + `:0px dashed #e4e7ed;`;
            } else {
              stylestr = stylestr + item + `var(--kanban--page--background);`;
            }
          } else if (item.indexOf("padding") != -1) {
            stylestr = stylestr + item.split("_").join("-") + `:${styleobj[item] * padding}px;`;
          } else if (item == "flex_direction") {
            if (!isFreePanel) {
              stylestr = stylestr + "flex-direction" + ":" + styleobj[item] + ";";
            }
          } else if (item == "justify_content") {
            if (!isFreePanel) {
              stylestr =
                stylestr + "justify-content" + ":" + styleobj[item] + ";";
            }
          } else if (item == "overflow" && styleobj[item] == "hidden") {
            stylestr = stylestr + "overflow" + ":" + "" + ";";
          } else {
            stylestr = stylestr + item + ":" + styleobj[item] + ";";
          }
        }
      });
      stylestr = stylestr + "box-sizing: border-box;";
      if (isFreePanel) {
        stylestr = stylestr + "position:relative;overflow:hidden;";
      }
      if (extensions && extensions.isVirtual) {
        stylestr = stylestr + "height:0%;padding:0px !important;";
      } else if (extensions && extensions.isVirtual == false) {
        stylestr = stylestr + "height:100%;";
      }
      /* 判断当前widget的权限 开始*/
      const widgteAuthorities = properties ? properties[widgetId] : {};
      if (widgteAuthorities && widgteAuthorities.permission) {
        const resourceId = widgteAuthorities.permission;
        let authorities = sessionStorage.getItem('authorities') ? JSON.parse(sessionStorage.getItem('authorities')) : {};
        if (!authorities[resourceId] || !authorities[resourceId].read) {
          stylestr = stylestr + "display:none;";
        }
      }
      /* 判断当前widget的权限 结束*/
      return stylestr;
    },
  },
  data() {
    return {
      childrendata: [],
    };
  },
  beforeDestroy() {
    this.$refs.preview = null; // 若存在递归ref
  },
};
</script>
<style scoped>
.page-level-hidden {
  position: absolute;
  width: 0;
  height: 0;
  overflow: hidden;
  opacity: 0;
  pointer-events: none;
}

.previewstyle {
  /* background-color: #e4e7ed !important; */
  background-color: var(--kanban--page--background) !important;
}

.heigh {
  height: 100% !important;
  width: 100% !important;
  box-sizing: border-box;
  border: 0 !important;
  box-sizing: border-box;
  background-clip: content-box;
  background-color: var(--kanban--page--background) !important;
}

.panelstyle {
  position: relative;
  background-clip: content-box;
}

.panelstyle > *:not(.panel-chrome) {
  position: relative;
  z-index: 1;
}

.darg-top {
  height: 100%;
  width: 100%;
  background-color: var(--kanban--panel--background);
}

.panel-chrome {
  position: absolute;
  left: 0;
  top: 0;
  right: 0;
  bottom: 0;
  z-index: 0;
  pointer-events: none;
}

.panel-chrome.is-pattern-hatch {
  background-image: repeating-linear-gradient(
    -45deg,
    rgba(255, 255, 255, 0.42),
    rgba(255, 255, 255, 0.42) 8px,
    rgba(139, 155, 179, 0.16) 8px,
    rgba(139, 155, 179, 0.16) 16px
  );
}

.panel-chrome.is-pattern-dots {
  background-image: radial-gradient(rgba(91, 107, 130, 0.35) 1px, transparent 1.5px);
  background-size: 10px 10px;
}

.panel-chrome.is-pattern-grid {
  background-image:
    linear-gradient(rgba(91, 107, 130, 0.22) 1px, transparent 1px),
    linear-gradient(90deg, rgba(91, 107, 130, 0.22) 1px, transparent 1px);
  background-size: 16px 16px;
}

.panel-empty {
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}
</style>
