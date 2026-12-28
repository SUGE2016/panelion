<template>
  <el-drawer :title="drawerTitle" :visible.sync="open" direction="rtl" size="420PX"
    custom-class="overlay-drawer" :show-close="false" :wrapper-closable="false">
    <div class="drawer-stack">
      <el-form class="drawer-form" label-position="top" :model="form">
        <el-form-item :label="$t('settingsEmbedName')" required>
          <el-input clearable v-model.trim="form.name" :placeholder="$t('settingsEmbedNamePlaceholder')"></el-input>
        </el-form-item>
        <el-form-item :label="$t('embedAppId')" :required="controlled">
          <el-input clearable v-model.trim="form.appId"></el-input>
        </el-form-item>
        <el-form-item :label="$t('pageEmbedSrc')" required>
          <el-input clearable v-model.trim="form.embed.src" :placeholder="$t('pageEmbedSrcPlaceholder')"></el-input>
        </el-form-item>
        <div class="drawer-switches">
          <div class="drawer-switch">
            <span class="drawer-switch__label">{{ $t("settingsEmbedVisible") }}</span>
            <el-switch v-model="form.visible" active-color="#183560" inactive-color="#c0c4cc"></el-switch>
          </div>
        </div>
        <el-form-item :label="$t('pageEmbedParams')">
          <div class="embed-params">
            <div class="embed-param" v-for="(item, index) in form.embed.params" :key="index">
              <el-input size="small" v-model.trim="item.key" :placeholder="$t('pageEmbedParamKey')"></el-input>
              <span class="embed-eq">=</span>
              <el-input size="small" v-model.trim="item.value" :placeholder="$t('pageEmbedParamValue')"></el-input>
              <button type="button" class="embed-param__del" @click="removeParam(index)">×</button>
            </div>
            <el-button type="text" @click="addParam">+ {{ $t("pageEmbedParamAdd") }}</el-button>
          </div>
        </el-form-item>
        <div class="drawer-more">
          <button type="button" class="drawer-more__toggle" @click="moreOpen = !moreOpen">
            <span>{{ $t("settingsEmbedMore") }}</span>
            <i :class="moreOpen ? 'el-icon-arrow-up' : 'el-icon-arrow-down'"></i>
          </button>
          <div v-show="moreOpen" class="drawer-more__body">
            <el-form-item :label="$t('settingsEmbedIcon')">
              <el-input clearable v-model.trim="form.icon" :placeholder="$t('settingsEmbedIconPlaceholder')"></el-input>
            </el-form-item>
            <el-form-item :label="$t('pageEmbedSandbox')">
              <el-input type="textarea" :rows="2" v-model="form.embed.sandbox"></el-input>
            </el-form-item>
            <el-form-item :label="$t('pageEmbedAllow')">
              <el-input v-model="form.embed.allow"></el-input>
            </el-form-item>
            <el-form-item :label="$t('pageEmbedReferrer')">
              <select v-model="form.embed.referrerpolicy" class="el-input__inner" :aria-label="$t('pageEmbedReferrer')">
                <option v-for="item in referrerPolicies" :key="item" :value="item">{{ item }}</option>
              </select>
            </el-form-item>
            <el-form-item :label="$t('pageEmbedLoading')">
              <select v-model="form.embed.loading" class="el-input__inner" :aria-label="$t('pageEmbedLoading')">
                <option value="eager">eager</option>
                <option value="lazy">lazy</option>
              </select>
            </el-form-item>
            <el-form-item :label="$t('pageEmbedName')">
              <el-input v-model.trim="form.embed.name"></el-input>
            </el-form-item>
            <div class="drawer-switches">
              <div class="drawer-switch">
                <span class="drawer-switch__label">{{ $t("pageEmbedFullscreen") }}</span>
                <el-switch v-model="form.embed.allowfullscreen" active-color="#183560" inactive-color="#c0c4cc"></el-switch>
              </div>
            </div>
          </div>
        </div>
      </el-form>
      <div class="drawer-foot">
        <div class="drawer-foot__actions">
          <el-button class="cancel" @click="close">{{ $t("cancel") }}</el-button>
          <el-button class="confirm" @click="ok">{{ $t("confirm") }}</el-button>
        </div>
      </div>
    </div>
  </el-drawer>
</template>

<script>
import { blankShellEmbed } from "../../util/shellEmbeds";
import { normalizeEmbed } from "../../util/pageEmbed";

export default {
  name: "ShellEmbedDrawer",
  props: { controlled: Boolean, saving: Boolean },
  data() {
    return {
      open: false,
      moreOpen: false,
      form: blankShellEmbed(),
      referrerPolicies: [
        "no-referrer",
        "no-referrer-when-downgrade",
        "origin",
        "origin-when-cross-origin",
        "same-origin",
        "strict-origin",
        "strict-origin-when-cross-origin",
        "unsafe-url",
      ],
    };
  },
  computed: {
    isEdit() {
      return !!this.form.id;
    },
    drawerTitle() {
      return this.isEdit ? this.$t("settingsEmbedEdit") : this.$t("settingsEmbedNew");
    },
  },
  methods: {
    show(item) {
      this.form = Object.assign(blankShellEmbed(), item || {}, {
        embed: normalizeEmbed(item && item.embed ? item.embed : {}),
      });
      this.moreOpen = false;
      this.open = true;
    },
    close() {
      this.open = false;
      this.form = blankShellEmbed();
      this.moreOpen = false;
    },
    addParam() {
      if (!this.form.embed.params) this.$set(this.form.embed, "params", []);
      this.form.embed.params.push({ key: "", value: "" });
    },
    removeParam(index) {
      this.form.embed.params.splice(index, 1);
    },
    ok() {
      if (this.saving) return;
      if (this.controlled && !this.form.appId) {
        this.$message.warning(this.$t("embedAppId"));
        return;
      }
      if (!this.form.name) {
        this.$message.warning(this.$t("settingsEmbedNameRequired"));
        return;
      }
      if (!String(this.form.embed.src || "").trim()) {
        this.$message.warning(this.$t("pageEmbedSrcRequired"));
        return;
      }
      this.form.embed = normalizeEmbed(this.form.embed);
      this.$emit("save", Object.assign({}, this.form, {
        embed: Object.assign({}, this.form.embed, { params: this.form.embed.params.slice() }),
      }));
    },
  },
};
</script>

<style lang="scss" scoped>
.embed-params {
  width: 100%;
}

.embed-param {
  display: flex;
  gap: 4PX;
  align-items: center;
  margin-bottom: 4PX;
}

.embed-eq {
  flex: none;
  color: #64748b;
  font-size: 13px;
  line-height: 28PX;
}

.embed-param__del {
  width: 22PX;
  height: 28PX;
  border: 0;
  background: none;
  cursor: pointer;
  font-size: 16px;
  line-height: 28PX;
  color: #64748b;
}
</style>
