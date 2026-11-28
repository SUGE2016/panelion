<template>
  <div class="layout_drawer">
    <el-drawer
      :before-close="cancelForm"
      :visible.sync="showselectpage"
      :direction="direction"
      size="20%"
      custom-class="demo-drawer"
      ref="drawer"
      :with-header="false"
    >
      <div class="layout_coment">
        <div class="material">
          <!-- 搜索栏 -->
          <div class="material_top">
            <el-input
              class="inline-input"
              v-model="pagenanme"
              placeholder="Quick Search"
              prefix-icon="el-icon-search"
              style="width: 100%"
              :clearable='true'
              @on-enter="serachbypagename"
            >
            </el-input>
          </div>
          <!-- 页面列表栏 -->
          <div class="material_list" v-loading="modelLoading">
            <div
              :class="{
                material_item: true,
                material_item_active:
                  selectpagedata && selectpagedata.id == item.id,
              }"
              v-for="(item, index) in pageList"
              :key="index"
              @click="selectpage(item)"
            >
              <div class="name">{{ item.name }}</div>
              <div :class="{code:true}">
                <!-- <i
                  class="el-icon-house"
                ></i> -->
                <img v-if="selectpagedata && selectpagedata.id == item.id" src="@/assets/img/select.png" alt="">
                <img v-else src="@/assets/img/unselect.png" alt="">
              </div>
            </div>
            <div v-if="pageList.length == 0" style="margin-top: 2vh">
              暂无更多
            </div>
          </div>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script>
export default {
  name: "SelectCurrentpage",
  data() {
    return {
      direction: "rtl",
      timer: null,
      loading: false,
      modelLoading:false,
      pagenanme:null,
      selectpagedata:{},
      searchDebounce:null,//搜索
    };
  },

  props: ["showselectpage", "pageList",'selectpageObj'],
  created(){
    this.searchDebounce = this.$_utils.debounce(this.serachbypagename, 500);
  },
  methods: {
    serachbypagename() {
      this.$emit('init',this.pagenanme)
      },
    // 选择page
    selectpage(pagedata){
      this.selectpagedata=Object.assign({},pagedata)

    },
    cancelForm() {
      this.$emit("hideselectpage", this.selectpagedata);
    },
  },
		watch: {
			selectpageObj: {
				handler (newName, oldName) {
					this.selectpagedata=Object.assign({},this.selectpageObj)
				},
				immediate: true,
				deep: true
			},
      pagenanme:{
        handler (newName, oldName) {
					this.searchDebounce();
				},
        deep: true
      },
		}
};
</script>
<style scoped lang="scss">
.layout_drawer {
  text-align: left;
  ::v-deep {
    .el-input__inner {
      height: 5vh !important;
      border-radius: 0px;
    }
    .el-input-number .el-input__inner {
      text-align: left !important;
    }
  }
}
$box-shadow: 0 0 10px rgb(158, 157, 157);
.layout_coment {
  display: flex;
  justify-content: space-between;
  flex-direction: column;
  height: 100%;
}
.drawerfoot {
  display: flex;
  justify-content: center;
  margin-bottom: 20px;
}
.material {
  width: 100%;
  max-height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  .material_top {
    height: 5vh;
    width: 100%;
  }
  .material_list::-webkit-scrollbar {
    width: 7px;
  }
  .material_list::-webkit-scrollbar-thumb {
    border-radius: 7px;
    background: #9da8b9;
    -webkit-border-radius: 7px;
    -moz-border-radius: 7px;
    -ms-border-radius: 7px;
    -o-border-radius: 7px;
  }
  .material_list {
    width: 100%;
    height: 95vh;
    max-height: 95vh;
    overflow-y: auto;
    background-color: #fff;
    box-shadow: $box-shadow;
    border-radius: 3px;
    -webkit-border-radius: 3px;
    -moz-border-radius: 3px;
    -ms-border-radius: 3px;
    -o-border-radius: 3px;
    transition: 1s;
    -webkit-transition: 1s;
    -moz-transition: 1s;
    -ms-transition: 1s;
    -o-transition: 1s;
    .add_layout {
      height: 50px;
      width: 100%;
      text-align: center;
      line-height: 50px;
      font-size: 16px;
      border-bottom: 1px solid #e4e7ed;
      cursor: pointer;
    }
    .material_item {
      border-left:5px solid #fff ;
      overflow: hidden;
      height: 50px;
      border-bottom: 1px solid #e4e7ed;
      display: flex;
      align-items: center;
      // flex-wrap: wrap;
      transition: 0.5s;
      -webkit-transition: 0.5s;
      -moz-transition: 0.5s;
      -ms-transition: 0.5s;
      -o-transition: 0.5s;
      .name {
        width: 100%;
        font-size: 16px;
        text-align: left;
        padding-left: 25px;
        // height: 50px;
        // line-height: 50px;
      }
      .code {
        width: 100%;
        text-align: left;
        font-size: 25px;
        padding-left: 25px;
        padding-right: 10px;
        display: flex;
        justify-content: flex-end;
        align-items: center;
      }
    }
    .material_item:hover {
      background-color: #ECEFF3;
      border-left:5px solid #183560 ;
    }
    .material_item_active {
      // background-color: #589cff;
      // color: #fff;
      background-color: #ECEFF3;
      border-left:5px solid #183560 ;
    }
    .material_itemcode_active {
      /* background-color: #ECEFF3;
      border-left:5px solid #183560 ; */
    }
  }
}
</style>