<template>
  <div :style="getstylestr(treedata.styles)" class="heigh">
    <template v-if="treedata.children && treedata.children.length">
      <!-- @click.stop="selectpanel(divitem,treedata)" -->
      <div v-for="divitem in treedata.children" :key="divitem.id" :style="getstylestr(divitem.styles)" :class="{
        panelstyle: true,
        activepanel: selectPanelId == divitem.id ? true : false,
      }">
        <template v-if="divitem.children && divitem.children.length > 0">
          <SlotTree ref="slot_tree" :treedata="divitem" :selectcomid="selectcomid" @checkMove="checkMove"
            @onEnd="onEnd" @start="start" @selectcomponts="selectcomponts" @deletecomponments="deletecomponments"
            @mouseentercom="mouseentercom" @mouseleavecom="mouseleavecom" @init="init" :widgetstate="widgetstate"
            :selectPanelId="selectPanelId" :showtype="showtype" @selectpanel="selectpanel" :pagestyle="pagestyle">
          </SlotTree>
        </template>
        <template v-else>
          <draggable :id="divitem.id" class="darg-top" :style="draggetstylestr(divitem.styles)"
            v-model="divitem.components" :disabled="false" group="site" animation="300" dragClass="dragClass"
            ghostClass="ghostClass" chosenClass="chosenClass" :move="checkMove" @start="start" @end="onEnd">
            <div v-for="(comitem, index) in divitem.components" :key="comitem.id"
              :class="{ active: selectcomid == comitem.id }" :style="getstylestr(comitem.styles, divitem.styles)">
              <el-tooltip :content="comitem.name" placement="bottom">
                <div :class="{ comstyles: true, currentcomstyle: selectcomid == comitem.id, }"
                  @mouseenter="mouseentercom(comitem)" @mouseleave="mouseleavecom(comitem)">
                  <!-- 编辑标签 -->
                  <span v-if="selectcomid == comitem.id" class="comicon"
                    @click.stop="selectcomponts(comitem, divitem.id, index)">
                    <i class="iconfont icon-bianji1 mapsicon"></i>
                  </span>
                  <!-- 删除标签 -->
                  <span v-if="selectcomid == comitem.id" class="comdelicon"
                    @click.stop="deletecomponments(comitem, divitem)">
                    <i class="iconfont icon-deleting mapsicon"></i>
                  </span>
                  <!-- 淡色的遮罩层 -->
                  <div class="mask-style" v-if="selectcomid == comitem.id"></div>
                  <AsyncComponent :id="comitem.id" :pageId="divitem.pageId" :ref="comitem.id" :url="comitem.src" :revision="comitem.version"
                    :name="comitem.componentName" :listen="comitem.listen" :listenEvent="comitem.listenEvent || comitem.listen" :emits="comitem.emits" :listens="comitem.listens" @init="init" :widgetstate="widgetstate"></AsyncComponent>
                </div>
              </el-tooltip>
            </div>
          </draggable>
        </template>
        <span v-if="!divitem.children.length && showtype != divitem.id" :style="icongetstylestr(divitem.styles)"
          class="pmoreicon" @click.stop="selectpanel(divitem)"><i class="el-icon-more"></i></span>
        <!-- panel 名称 -->
        <span class="panel-name" v-if="divitem.children == 0 && divitem.components.length == 0">{{ divitem.name }}</span>
      </div>
    </template>
    <template v-else>
      <draggable :id="treedata.id" class="darg-top" :style="draggetstylestr(treedata.styles)"
        :list="treedata.components" :disabled="false" group="site" animation="300" dragClass="dragClass"
        ghostClass="ghostClass" chosenClass="chosenClass" :move="checkMove" @start="start" @end="onEnd">
        <div v-for="(comitem, index) in treedata.components" :key="comitem.id"
          :class="{ active: selectcomid == comitem.id }" :style="getstylestr(comitem.styles, treedata.styles)">
          <el-tooltip :content="comitem.name" placement="bottom">
            <div :class="{ comstyles: true, currentcomstyle: selectcomid == comitem.id, }"
              @mouseenter="mouseentercom(comitem)" @mouseleave="mouseleavecom(comitem)">
              <span v-if="selectcomid == comitem.id" class="comicon"
                @click.stop="selectcomponts(comitem, treedata.id, index)">
                <!-- 编辑标签 -->
                <i class="iconfont icon-bianji1"></i>
              </span>
              <span v-if="selectcomid == comitem.id" class="comdelicon"
                @click.stop="deletecomponments(comitem, treedata)">
                <!-- 删除标签 -->
                <i class="iconfont icon-deleting mapsicon"></i>
              </span>
              <div class="mask-style" v-if="selectcomid == comitem.id"></div>
              <AsyncComponent :ref="comitem.id" :id="comitem.id" :pageId="comitem.pageId" :url="comitem.src" :revision="comitem.version"
                :name="comitem.componentName" :listen="comitem.listen" :listenEvent="comitem.listenEvent || comitem.listen" :emits="comitem.emits" :listens="comitem.listens" @init="init" :widgetstate="widgetstate"></AsyncComponent>
            </div>
          </el-tooltip>
        </div>
      </draggable>
    </template>
    <span v-if="!treedata.children.length && showtype != treedata.id" :style="icongetstylestr(treedata.styles)"
      class="pmoreicon" @click.stop="selectpanel(treedata)"><i class="el-icon-more"></i></span>
  </div>
</template>
<script>
import draggable from "vuedraggable";
import AsyncComponent from "./AsyncComponent.vue";
export default {
  name: "SlotTree",
  created() { },
  components: { draggable, AsyncComponent },
  props: [
    "treedata",
    "selectcomid",
    "selectPanelId",
    "showtype",
    "pagestyle",
    "widgetstate",
  ],
  methods: {
    recursiveFindRef(sourceRef, targetId) {
      let result = sourceRef[targetId];
      const findWidgetRef = (panelRefs) => {
        return (
          Array.isArray(panelRefs) &&
          panelRefs.length &&
          panelRefs.find((panelRef) => {
            if (panelRef.$refs[targetId]) result = panelRef.$refs[targetId];
            return (
              panelRef.$refs[targetId] ||
              findWidgetRef(panelRef.$refs.slot_tree || null)
            );
          })
        );
      };
      !result && findWidgetRef(sourceRef.slot_tree || null);
      return result[0].$children[0] || null;
    },
    /* 动态组件会触发的事件 开始*/
    // widget初始化会加载
    init(widgetdata, id) {
      this.$emit("init", widgetdata, id);
    },
    // widget获取configtable数据
    // 获取头部
    getFunctionalComponents(id, eventName) {
      const ref = this.recursiveFindRef(this.$refs, id);
      if (ref) {
        return ref[eventName]();
      }
    },
    // 头部功能触发的事件
    eventBus(id, eventName) {
      const ref = this.recursiveFindRef(this.$refs, id);
      if (ref) {
        ref[eventName]();
      }
    },
    /* 动态组件会触发的事件 结束*/
    checkMove(e) {
      this.$emit("checkMove", e);
    },
    start(e) {
      this.$emit("start", e);
    },
    onEnd(e) {
      this.$emit("onEnd", e);
    },
    // 获取样式字符串
    getstylestr(styleobj, panelStyles) {
      if (!styleobj) return;
      if (panelStyles && panelStyles.position_mode === "free") {
        const left = styleobj.pos_left !== undefined ? styleobj.pos_left : 0;
        const top = styleobj.pos_top !== undefined ? styleobj.pos_top : 0;
        const width = styleobj.pos_width !== undefined ? styleobj.pos_width : 10;
        const height = styleobj.pos_height !== undefined ? styleobj.pos_height : 10;
        return `position:absolute;left:${left}%;top:${top}%;width:${width}%;height:${height}%;box-sizing:border-box;`;
      }
      const padding = this.pagestyle ? this.pagestyle.padding : 0;
      let stylearr = Object.keys(styleobj);
      let stylestr = "";
      stylearr.forEach((item) => {
        if (
          item === "position_mode" ||
          item === "pos_left" ||
          item === "pos_top" ||
          item === "pos_width" ||
          item === "pos_height"
        ) {
          return;
        }
        if (styleobj[item]) {
          if (item == "width" || item == "height") {
            stylestr = stylestr + item + ":" + styleobj[item] + "%;";
          } else if (item == "border" && styleobj[item]) {
            if (padding) {
              stylestr = stylestr + item + `:0px dashed #e4e7ed;`;
            } else {
              stylestr = stylestr + item + `:1px dashed #e4e7ed;`;
            }
            // stylestr=stylestr + item + `:0px dashed #e4e7ed;`;
          } else if (item.indexOf("padding") != -1) {
            stylestr =
              stylestr +
              item.split("_").join("-") +
              `:${styleobj[item] * padding}px;`;
          } else if (item == "flex_direction") {
            stylestr = stylestr + "flex-direction" + ":" + styleobj[item] + ";";
          } else if (item == "justify_content") {
            stylestr =
              stylestr + "justify-content" + ":" + styleobj[item] + ";";
          } else if (item == "overflow" && styleobj[item] == "hidden") {
            stylestr = stylestr + "overflow" + ":" + "" + ";";
          } else {
            stylestr = stylestr + item + ":" + styleobj[item] + ";";
          }
        }
      });
      stylestr =
        stylestr + "box-sizing: border-box;";
      // stylestr + "background-color:#fff;" + "box-sizing: border-box;";
      return stylestr;
    },
    // drag获取样式
    draggetstylestr(styleobj) {
      if (!styleobj) return;
      if (styleobj.position_mode === "free") {
        return "position:relative;width:100%;height:100%;overflow:hidden;";
      }
      // console.log("拿到的数据", styleobj);
      let stylearr = Object.keys(styleobj);
      let stylestr = "";
      // display：flex和overflow：auto不能共存
      if (styleobj["overflow"] == "auto") {
        stylestr = stylestr + "overflow" + ":" + styleobj["overflow"] + ";";
      } else {
        stylearr.forEach((item) => {
          if (styleobj[item]) {
            if (item == "flex_direction") {
              stylestr =
                stylestr + "flex-direction" + ":" + styleobj[item] + ";";
            } else if (item == "justify_content") {
              stylestr =
                stylestr + "justify-content" + ":" + styleobj[item] + ";";
            } else if (item == "display") {
              stylestr = stylestr + item + ":" + styleobj[item] + ";";
            }
          }
        });
      }
      return stylestr;
    },
    // icon获取自己的样式
    icongetstylestr(styleobj) {
      if (!styleobj) return;
      const padding = this.pagestyle ? this.pagestyle.padding : 0;
      //  console.log("拿到的数据",this.pagestyle);
      let stylearr = Object.keys(styleobj);
      let stylestr = "";
      stylearr.forEach((item) => {
        if (item == "padding_top") {
          stylestr = stylestr + "top" + `:${styleobj[item] * padding}px;`;
        } else if (item == "padding_left") {
          stylestr = stylestr + "left" + `:${styleobj[item] * padding + 5}px;`;
        } else if (item == "padding" && styleobj[item] == 1) {
          stylestr =
            stylestr +
            "top" +
            `:${styleobj[item] * padding}px;` +
            "left" +
            `:${styleobj[item] * padding + 5}px;`;
        }
      });
      return stylestr;
    },
    // 选择组件
    selectcomponts(comitem, panelId, index) {
      this.$emit("selectcomponts", comitem, panelId, index);
    },
    // 删除选择的组件
    deletecomponments(comitem, allcomite) {
      this.$emit("deletecomponments", comitem, allcomite);
    },
    // 鼠标移入组件内
    mouseentercom(comdata) {
      this.$emit("mouseentercom", comdata);
    },
    mouseleavecom(comdata) {
      this.$emit("mouseleavecom", comdata);
    },
    selectpanel(paneldata, fapanel) {
      this.$emit("selectpanel", paneldata, fapanel);
    },
    /* 编辑panel 结束*/
  },
  data() {
    return {
      childrendata: [],
      // showtype: null,
    };
  },
};
</script>
<style lang="scss" scoped>
.mapsicon {
  font-size: 18px;
  color: #fff;
}

.heigh {
  height: 100% !important;
  width: 100% !important;
  // background-color: #e4e7ed !important;
  background-color: var(--kanban--page--background) !important;
  position: relative;
  box-sizing: border-box;
  border: 0 !important;
  background-clip: content-box;
}

.panelstyle {
  position: relative;
  background-clip: content-box;
  .panel-name {
    font-size: 18px;
    position: absolute;
    top: 50%;
    left: 50%;
    transform: translate(-50%,-50%);
  }
}

.activepanel {
  color: #fff;
  background-color: #589cff !important;
}

.active {
  // background-color: #589cff;
}

.darg-top {
  height: 100%;
  width: 100%;
  // background-color: #fff;
  background-color: var(--kanban--panel--background);
  border: 1px dashed #9da8b9;
  padding-left: 23px;
  overflow: auto;
}

.darg-top:hover {
  border: 1px dashed #589cff;
  box-shadow: 0 0 10px rgba(88, 156, 255, 0.5);
}

.darg-top:hover {
  .pmoreicon {
    // padding: 15px;
  }
}

.pmoreicon {
  cursor: pointer;
  position: absolute;

  // right: 5px;
  // top: 0px;
  // z-index: 1000;
  i {
    font-size: 20px;
    color: rgba(88, 156, 255, 0.5);
  }
}

.moreicon {
  cursor: pointer;
  font-size: 20px;
  position: absolute;
  right: 0;
  top: 0;
}

.comstyles {
  height: 100%;
  width: 100%;
  position: relative;

  .mask-style {
    position: absolute;
    top: 0;
    left: 0;
    width: 100%;
    height: 100%;
    background-color: rgba(88, 156, 255, 0.5);
    z-index: 999;
  }

  .comicon {
    display: flex;
    align-items: center;
    justify-content: center;
    width: 28px;
    height: 28px;
    cursor: pointer;
    font-size: 20px;
    position: absolute;
    right: 28px;
    top: 0;
    z-index: 1000;
    opacity: 1;
    background-color: #c9d7ec;
  }

  .comdelicon {
    display: flex;
    align-items: center;
    justify-content: center;
    width: 28px;
    height: 28px;
    background-color: #ff8487;
    cursor: pointer;
    font-size: 20px;
    position: absolute;
    right: 0px;
    top: 0px;
    z-index: 1000;
    opacity: 1;
  }
}

.comstyles:hover {
  border: 1px dashed #589cff;
  box-shadow: 0 0 10px rgba(88, 156, 255, 0.5);
}

.currentcomstyle {
  // box-shadow: 0 0 10px #589cff;
}

.morediv {
  font: 14px;
  position: absolute;
  right: 5px;
  top: 5px;
  box-shadow: 0 0 10px rgb(158, 157, 157);

  div {
    cursor: pointer;
    width: 100px;
    height: 25px;
    line-height: 25px;
    border-bottom: 1px solid #e4e7ed;
  }
}
</style>
