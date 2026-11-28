<template>
    <div class="content">
        <el-row class="el-rowTitleStyle">
            <el-col :span="12" class="el-colTitleLabel">基础设置</el-col>
        </el-row>
        <el-row class="el-rowStyle">
            <el-col :span="6" class="el-rowLabel">地址</el-col>
            <el-col :span="18">
                <el-input v-model="config.src" placeholder="例如 https://example.com/#/path"></el-input>
            </el-col>
            <el-col :span="6" class="el-rowLabel">查询参数</el-col>
            <el-col :span="18">
                <div class="embed-param" v-for="(item, index) in config.params" :key="index">
                    <el-input size="small" v-model.trim="item.key" placeholder="key"></el-input>
                    <span class="embed-eq">=</span>
                    <el-input size="small" v-model.trim="item.value" placeholder="值"></el-input>
                    <button type="button" class="embed-param__del" @click="removeParam(index)">×</button>
                </div>
                <el-button type="text" @click="addParam">+ 添加</el-button>
            </el-col>
            <el-col :span="6" class="el-rowLabel">背景颜色</el-col>
            <el-col :span="18" class="el-rowControl">
                <el-color-picker v-model="config.background"></el-color-picker>
            </el-col>
        </el-row>
        <el-row class="el-rowTitleStyle">
            <el-col :span="12" class="el-colTitleLabel">iframe 选项</el-col>
        </el-row>
        <el-row class="el-rowStyle">
            <el-col :span="6" class="el-rowLabel">sandbox</el-col>
            <el-col :span="18">
                <el-input type="textarea" :rows="2" v-model="config.sandbox"></el-input>
            </el-col>
            <el-col :span="6" class="el-rowLabel">allow</el-col>
            <el-col :span="18">
                <el-input v-model="config.allow"></el-input>
            </el-col>
            <el-col :span="6" class="el-rowLabel">referrerpolicy</el-col>
            <el-col :span="18">
                <el-select size="medium" style="width:100%" v-model="config.referrerpolicy" :popper-append-to-body="false">
                    <el-option v-for="item in referrerPolicies" :key="item" :label="item" :value="item"></el-option>
                </el-select>
            </el-col>
            <el-col :span="6" class="el-rowLabel">loading</el-col>
            <el-col :span="18">
                <el-select size="medium" style="width:100%" v-model="config.loading" :popper-append-to-body="false">
                    <el-option label="eager" value="eager"></el-option>
                    <el-option label="lazy" value="lazy"></el-option>
                </el-select>
            </el-col>
            <el-col :span="6" class="el-rowLabel">name</el-col>
            <el-col :span="18">
                <el-input v-model="config.name"></el-input>
            </el-col>
            <el-col :span="6" class="el-rowLabel">allowfullscreen</el-col>
            <el-col :span="18" class="el-rowControl">
                <el-switch v-model="config.allowfullscreen"></el-switch>
            </el-col>
        </el-row>
    </div>
</template>
<script>
import { readProperties } from "../../../hostBridge";
import { normalizeIframeConfig } from "../embed.js";
export default {
    data() {
        return {
            config: normalizeIframeConfig(),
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
    props: ["id"],
    computed: {
    },
    mounted() {
        this.close();
    },
    methods: {
        addParam() {
            if (!this.config.params) this.$set(this.config, "params", []);
            this.config.params.push({ key: "", value: "" });
        },
        removeParam(index) {
            this.config.params.splice(index, 1);
        },
        close() {
            const row = readProperties(this.id);
            this.config = normalizeIframeConfig(row && row.config);
        },
        submit() {
            const config = normalizeIframeConfig(this.config);
            config.params = (config.params || []).filter(function (item) {
                return item && String(item.key || "").trim();
            });
            return { config: config };
        },
    },
};
</script>
<style lang="scss" scoped>
.content {
    margin-bottom: 20px;
    width: 100%;
    font-size: 20px;

    .el-rowTitleStyle {
        width: 100%;

        .el-colTitleLabel {
            height: 37px;
            font-size: 16px;
            color: #364a68;
            display: flex;
            align-items: center;
            margin: 5px 0;
        }
    }

    .el-rowStyle {
        min-height: 50px;
        line-height: 50px;
        background-color: #f1f4f8;
        padding-bottom: 10px;
        padding-right: 10px;

        .el-rowLabel {
            font-size: 14px;
            color: #364a68;
            text-align: center;
        }

        .el-rowControl {
            display: flex;
            align-items: center;
            min-height: 50px;
        }
    }
}

.embed-param {
    display: flex;
    gap: 4px;
    align-items: center;
    margin: 4px 0;
    line-height: 28px;
}

.embed-param ::v-deep .el-input__inner {
    height: 28px;
    line-height: 28px;
    font-size: 13px;
    padding: 0 8px;
}

.embed-eq {
    flex: none;
    color: #64748b;
    font-size: 13px;
    line-height: 28px;
}

.embed-param__del {
    width: 22px;
    height: 28px;
    border: 0;
    background: none;
    cursor: pointer;
    font-size: 16px;
    line-height: 28px;
    color: #64748b;
}
</style>
