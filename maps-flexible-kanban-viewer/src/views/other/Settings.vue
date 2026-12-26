<template>
  <div class="settings">
    <h1>{{ $t("settings") }}</h1>

    <section class="card">
      <h2>{{ $t("settingsAccount") }}</h2>
      <p class="hint">{{ $t("settingsAutoLoginHint") }}</p>
      <div class="row">
        <span class="label">{{ $t("settingsAutoLogin") }}</span>
        <el-switch
          v-model="autoLogin"
          active-color="#183560"
          inactive-color="#c0c4cc"
          @change="onAutoLogin"
        />
      </div>
    </section>

    <section class="card" v-if="creatorOn">
      <h2>{{ $t("settingsCreateMenus") }}</h2>
      <p class="hint">{{ $t("settingsCreateMenusHint") }}</p>
      <div class="row" v-for="name in createNames" :key="name">
        <span class="label">{{ $t(name) }}</span>
        <el-switch
          v-model="flags[name]"
          active-color="#183560"
          inactive-color="#c0c4cc"
          @change="onFlag"
        />
      </div>
    </section>
    <section class="card" v-if="managerOn">
      <h2>{{ $t("settingsManageMenus") }}</h2>
      <p class="hint">{{ $t("settingsManageMenusHint") }}</p>
      <div class="row">
        <span class="label">{{ $t("manage") }}</span>
        <el-switch
          v-model="flags.manage"
          active-color="#183560"
          inactive-color="#c0c4cc"
          @change="onFlag"
        />
      </div>
    </section>

    <section class="card" v-if="manageEmbeds">
      <h2>{{ $t("settingsEmbeds") }}</h2>
      <p class="hint">{{ $t("settingsEmbedsHint") }}</p>
      <div class="row embed-row" v-for="item in embeds" :key="item.id">
        <div class="embed-meta">
          <span class="label">{{ item.name }} {{ item.blocked ? $t("embedBlocked") : "" }}</span>
          <span class="embed-src" :title="item.embed && item.embed.src">{{ item.embed && item.embed.src }}</span>
        </div>
        <div class="embed-actions">
          <el-switch
            :disabled="item.blocked || saving"
            v-model="item.visible"
            active-color="#183560"
            inactive-color="#c0c4cc"
            @change="onEmbedVisible(item)"
          />
          <button type="button" class="text-btn" @click="editEmbed(item)">{{ $t("settingsEmbedEdit") }}</button>
          <button type="button" class="text-btn is-danger" @click="removeEmbed(item)">{{ $t("settingsEmbedDelete") }}</button>
        </div>
      </div>
      <button type="button" class="add-btn" @click="addEmbed">+ {{ $t("settingsEmbedNew") }}</button>
      <div v-for="(item, i) in legacy" :key="'legacy-' + i" class="row">
        <span>{{ item.name }}</span>
        <button type="button" class="text-btn" @click="editEmbed({ ...item, id: '' })">{{ $t("embedImport") }}</button>
      </div>
    </section>

    <ShellEmbedDrawer :controlled="controlled" :saving="saving" ref="embedDrawer" @save="saveEmbed" />
  </div>
</template>

<script>
import { readCreateMenus, writeCreateMenus } from "../../util/createMenus";
import { readLegacyShellEmbeds } from "../../util/shellEmbeds";
import { isAutoLoginOn, setAutoLogin, saveKanbanAuth } from "../../util/autoLogin";
import ShellEmbedDrawer from "./ShellEmbedDrawer.vue";

export default {
  name: "Settings",
  components: { ShellEmbedDrawer },
  inject: {
    applyCreateMenus: { default: null },
    applyShellEmbeds: { default: null },
  },
  data() {
    return {
      creatorOn: false,
      managerOn: false,
      autoLogin: isAutoLoginOn(),
      flags: readCreateMenus(),
      createNames: ["appEditor", "theme"],
      embeds: [],
      legacy: [],
      manageEmbeds: false,
      controlled: false,
      saving: false,
    };
  },
  methods: {
    async refreshEmbeds() {
      const res = await this.$api.getShellEmbeds(false);
      this.embeds = res.result || [];
      this.legacy = readLegacyShellEmbeds().filter(old =>
        !this.embeds.some(row => row.name === old.name && row.embed.src === old.embed.src));
    },
    onFlag() {
      writeCreateMenus(this.flags);
      if (this.applyCreateMenus) this.applyCreateMenus();
    },
    onEmbedVisible(item) {
      this.saveEmbed(item, true);
    },
    addEmbed() {
      this.$refs.embedDrawer.show();
    },
    editEmbed(item) {
      this.$refs.embedDrawer.show(item);
    },
    async saveEmbed(item, toggle = false, remove = false) {
      if (this.saving) return;
      this.saving = true;
      try {
        const res = remove ? await this.$api.deleteShellEmbed(item.id) : await this.$api.saveShellEmbed(item);
        if (res.code !== 0) throw new Error();
        if (!remove && !toggle) this.$refs.embedDrawer.close();
        if (this.applyShellEmbeds) this.applyShellEmbeds(item.id);
      } catch (e) {
        if (toggle) item.visible = !item.visible;
        this.$message.error(this.$t("embedSaveError"));
        return;
      } finally {
        this.saving = false;
      }
      await this.refreshEmbeds().catch(() => { this.embeds = []; });
    },
    removeEmbed(item) {
      this.$confirm(this.$t("settingsEmbedDeleteConfirm", { name: item.name }), this.$t("settingsEmbedDelete"), {
        confirmButtonText: this.$t("confirm"),
        cancelButtonText: this.$t("cancel"),
      }).then(() => {
        this.saveEmbed(item, false, true);
      }).catch(() => {});
    },
    onAutoLogin(on) {
      setAutoLogin(on);
      if (on) {
        saveKanbanAuth({
          token: sessionStorage.getItem("token") || "",
          username: sessionStorage.getItem("username") || "",
          userId: sessionStorage.getItem("userId") || "",
        });
      }
    },
  },
  created() {
    var self = this;
    this.$api.getNav().then(function (res) {
      var body = res && res.result;
      self.manageEmbeds = !!(body && body.manageEmbeds);
      self.controlled = !!(body && body.controlled);
      if (self.manageEmbeds) self.refreshEmbeds().catch(() => { self.embeds = []; });
      var creator = body && body.creator;
      var manager = body && body.manager;
      self.creatorOn = !!(creator && creator.enabled && creator.base);
      self.managerOn = !!(manager && manager.enabled && manager.base);
    }).catch(function () {
      self.creatorOn = false;
      self.managerOn = false;
    });
  },
};
</script>

<style lang="scss" scoped>
.settings {
  box-sizing: border-box;
  flex: 1 1 auto;
  min-height: 0;
  width: 100%;
  overflow-x: hidden;
  overflow-y: auto;
  max-width: 720px;
  margin: 0 auto;
  padding: 24PX 20PX 40PX;
  text-align: left;
  color: #183560;
}

h1 {
  margin: 0 0 20PX;
  font-size: 20px;
  font-weight: 600;
  line-height: 28PX;
}

.card {
  margin-bottom: 16PX;
  padding: 16PX 20PX 20PX;
  background: #fff;
  border-radius: 4PX;
}

h2 {
  margin: 0 0 12PX;
  font-size: 15px;
  font-weight: 600;
  line-height: 22PX;
}

.hint {
  margin: 0 0 16PX;
  font-size: 13px;
  line-height: 20PX;
  color: #5b6b82;
  word-break: break-word;
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  box-sizing: border-box;
  min-height: 44PX;
  margin-top: 8PX;
  padding: 10PX 14PX;
  background: #f4f6f9;
  border-width: 1PX;
  border-style: solid;
  border-color: #e4e8ee;
  border-radius: 4PX;
}

.row:first-of-type {
  margin-top: 0;
}

.label {
  font-size: 14px;
  line-height: 22PX;
}

.embed-row {
  align-items: flex-start;
  gap: 12PX;
}

.embed-meta {
  min-width: 0;
  flex: 1;
}

.embed-src {
  display: block;
  margin-top: 4PX;
  font-size: 12px;
  line-height: 18PX;
  color: #5b6b82;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.embed-actions {
  display: flex;
  align-items: center;
  gap: 8PX;
  flex: none;
}

.text-btn {
  border: 0;
  padding: 0;
  background: none;
  color: #2f4a6d;
  font-size: 13px;
  line-height: 20PX;
  cursor: pointer;
}

.text-btn.is-danger {
  color: #c45656;
}

.add-btn {
  margin-top: 12PX;
  height: 36PX;
  padding: 0 12PX;
  border: 1PX dashed #c5d0de;
  border-radius: 4PX;
  background: #f8fafc;
  color: #183560;
  font-size: 13px;
  cursor: pointer;
}

::v-deep .el-switch {
  height: 20PX;
  line-height: 20PX;
}

::v-deep .el-switch__core {
  box-sizing: border-box;
  width: 40PX !important;
  height: 20PX !important;
  border: 0 !important;
  border-radius: 10PX !important;
}

::v-deep .el-switch__core::after {
  width: 16PX;
  height: 16PX;
  top: 2PX;
  left: 2PX;
  border-radius: 50%;
}

::v-deep .el-switch.is-checked .el-switch__core::after {
  left: 100%;
  margin-left: -18PX;
}

.empty {
  margin: 0;
  font-size: 14px;
  line-height: 22PX;
  color: #5b6b82;
}
</style>
