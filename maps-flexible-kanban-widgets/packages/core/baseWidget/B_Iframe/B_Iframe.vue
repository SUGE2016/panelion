<template>
    <div class="iframe" :style="frameStyle">
        <iframe
            v-if="frameAttrs.src"
            ref="iframe"
            v-bind="frameAttrs"
            width="100%"
            height="100%"
        ></iframe>
    </div>
</template>

<script>
import { readProperties } from "../../hostBridge";
import setIframe from "./Modal/setIframe.vue";
import { iframeAttrs, normalizeIframeConfig } from "./embed.js";
export default {
    name: "B_Iframe",
    data() {
        return {
            loading: false,
            config: normalizeIframeConfig(),
            functionalZone: [],
            attribute: [
                {
                    customized: true,
                    element: setIframe,
                    label: "设置嵌入页",
                },
            ],
            widgetEventBus: [],
            widgetrouterevent: [],
        };
    },
    created() {
        this.syncConfig();
    },
    mounted() {
        this.$emit("init", {
            widgetdata: this.functionalZone,
            id: this.id,
            widgetevent: this.widgetEventBus,
            widgetrouterevent: this.widgetrouterevent,
        });
    },
    computed: {
        storedConfig() {
            const row = readProperties(this.id);
            return row && row.config ? row.config : null;
        },
        frameAttrs() {
            return iframeAttrs(this.config);
        },
        frameStyle() {
            return this.config.background ? `background-color:${this.config.background};` : "";
        },
    },
    props: ["id", "widgetstate", "pageId"],
    methods: {
        getEditComponents() {
            return this.attribute;
        },
        syncConfig() {
            this.config = normalizeIframeConfig(this.storedConfig);
        },
    },
    watch: {
        storedConfig: {
            handler() {
                this.syncConfig();
            },
            deep: true,
        },
    },
};
</script>

<style lang="scss" scoped>
.iframe {
    height: 100%;
    width: 100%;
    min-width: 0;
    min-height: 0;
    overflow: hidden;
    display: flex;
    align-items: stretch;
}
.iframe iframe {
    display: block;
    border: 0;
    width: 100%;
    height: 100%;
    min-width: 0;
    min-height: 0;
}
</style>
