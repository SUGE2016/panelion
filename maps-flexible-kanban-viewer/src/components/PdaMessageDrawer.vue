<template>
    <el-drawer :visible.sync="visible" :direction="'rtl'" :closable="true" :show-close="false"
        :size="isMobile ? '75%' : '30%'" class="message-drawer" ref="drawer" :withHeader="false"
        :wrapper-closable="true">
        <div class="message-drawer-body" @close="closeMessageModal">
            <!-- 消息头部 -->
            <div class="drawer-header">
                <div class="unread-count">消息列表<span>{{ unreadCount }}</span></div>
                <div class="total-count">共{{ totalMessages }}</div>
            </div>
            <!-- 新增操作栏 -->
            <div class="message-actions-bar">
                <el-button type="primary" :loading="deleteAllLoading" @click="handleMarkAllRead">全部已读</el-button>
                <el-dropdown size="medium" @click="handleDeleteRead" @command="handleCommand" split-button
                    :loading="deleteReadLoading" type="primary">
                    删除已读
                    <el-dropdown-menu slot="dropdown">
                        <el-dropdown-item command="delete-all" :disabled="deleteAllMsgLoading">{{ deleteAllMsgLoading ?
                            '删除中...' : '删除全部' }}</el-dropdown-item>
                    </el-dropdown-menu>
                </el-dropdown>
            </div>

            <!-- 新增标签栏 -->
            <el-tabs v-model="activeTab" @tab-click="handleTabChange">
                <el-tab-pane label="全部" name="all"></el-tab-pane>
                <el-tab-pane label="未读" name="unread"></el-tab-pane>
            </el-tabs>

            <!-- 消息列表 -->
            <div v-infinite-scroll="loadMore"
                :infinite-scroll-disabled="isLoading || messageInfo.length >= totalMessages"
                :infinite-scroll-distance="50" class="message-list scrollbar-body" style="overflow:auto"
                v-loading="initLoading">
                <div v-for="(msg, index) in messageInfo" :key="index" class="message-item"
                    :class="{ 'unread': !msg.read }">
                    <div class="message-time">{{ msg.createdTime ? $util.formatDate(msg.createdTime) : '-' }}</div>
                    <div class="message-content">{{ msg.description }}</div>
                    <div class="message-actions">
                        <el-button class="mark-button" :loading="readLoading == msg.id" v-if="!msg.read"
                            @click="markAsRead(msg)">
                            已读
                        </el-button>
                        <el-button class="mark-button" @click="deleteMessage(msg)" :loading="deleteLoading == msg.id">
                            删除
                        </el-button>
                    </div>
                </div>
            </div>
        </div>
    </el-drawer>
</template>

<script>
export default {
    props: {
        messageInfo: { type: Array, default: () => [] },
        totalMessages: { type: Number, default: 0 },
        unreadCount: { type: Number, default: 0 },
        isMobile: { type: Boolean, default: false },
    },
    data() {
        return {
            drawerSize: '30%',
            deleteAllLoading: false,//删除全部loading
            readLoading: null,//已读loading
            deleteLoading: null,//已读loading
            initLoading: false,//已读loading
            deleteReadLoading: false,//已读loading
            deleteAllMsgLoading: false,//已读loading
            visible: false,
            baseUrl: window._config ? window._config.baseUrlMessage : "",
            isLoading: false,
            activeTab: 'all', // 新增标签状态（all/unread）
        };
    },
    methods: {
        // 全部标记已读
        async handleMarkAllRead() {
            try {
                this.deleteAllLoading = true;
                await this.$widget.service({
                    url: `${this.baseUrl}/api/message/readAll`,
                    method: "put"
                });
                this.deleteAllLoading = false;
                // 本地更新所有消息为已读
                this.$emit('resetPage'); // 触发父组件重置分页
                this.$emit('loadMore', this.activeTab);
                this.$message.success('全部标记已读成功');
            } catch (err) {
                this.deleteAllLoading = false;
                this.$message.error('全部标记已读失败');
            }
        },
        // 删除已读消息
        async handleDeleteRead() {
            try {
                this.deleteReadLoading = true;  // 开始加载
                await this.$widget.service({
                    url: `${this.baseUrl}/api/message/deleteAllRead`,
                    method: "delete"
                });
                this.deleteReadLoading = false;  // 结束加
                // 本地过滤掉已读消息
                this.$emit('resetPage'); // 触发父组件重置分页
                this.$emit('loadMore', this.activeTab);
                this.$emit('changeMessageReminder');
                this.$message.success('删除已读消息成功');
            } catch (err) {
                this.deleteReadLoading = false;  // 结束加
                this.$message.error('删除已读消息失败');
            }
        },
        // 点击了下拉菜单
        handleCommand(command) {
            if (command === 'delete-all') {
                this.handleDeleteAll(); // 调用删除全部方法
            }
        },
        // 删除全部消息
        async handleDeleteAll() {
            try {
                this.deleteAllMsgLoading = true;  // 开始
                await this.$widget.service({
                    url: `${this.baseUrl}/api/message/deleteAll`,
                    method: "delete"
                });
                this.deleteAllMsgLoading = false;  // 开始
                // 清空本地消息列表
                this.$emit('update:messageInfo', []);
                this.$message.success('删除全部消息成功');
                this.$emit('changeMessageReminder');
            } catch (err) {
                this.deleteAllMsgLoading = false;  // 开始
                this.$message.error('删除全部消息失败');
            }
        },
        // 标签切换处理
        handleTabChange(tab) {
            this.activeTab = tab.name;
            this.$emit('tabChange', tab.name); // 通知父组件标签切换
            this.$emit('resetPage'); // 触发父组件重置分页
            this.$emit('loadMore', this.activeTab);
        },
        // 加载更多（触发父组件分页）
        loadMore() {
            if (this.isLoading || this.messageInfo.length >= this.totalMessages) return;
            this.isLoading = true;
            this.$emit('loadMore', this.activeTab); // 传递当前标签状态
        },
        // 标记已读
        async markAsRead(msg) {
            try {
                this.readLoading = msg.id;
                await this.$widget.service({
                    url: `${this.baseUrl}/api/message/${msg.id}/read`,
                    method: "put"
                });
                this.readLoading = null;
                // 本地更新状态
                const index = this.messageInfo.findIndex(m => m.id === msg.id);
                if (index !== -1) {
                    this.$emit('update:messageInfo', this.messageInfo.map((item, position) =>
                        position === index ? { ...item, read: true } : item));
                }
                this.$emit('changeMessageReminder');
            } catch (err) {
                this.readLoading = null;
                this.$message.error('标记已读失败');
            }
        },
        // 删除消息
        async deleteMessage(msg) {
            try {
                this.deleteLoading = msg.id;
                await this.$widget.service({
                    url: `${this.baseUrl}/api/message/batch/delete`,
                    method: "delete",
                    data: [msg.id] // 传递消息ID数组作为请求体的dat
                });
                this.deleteLoading = null;
                // 本地删除消息
                this.$emit('resetPage'); // 触发父组件重置分页
                this.$emit('loadMore', this.activeTab);
                this.$emit('changeMessageReminder');
            } catch (err) {
                this.deleteLoading = null;
                this.$message.error('删除消息失败');
            }
        },
        // 关闭抽屉时更新状态
        handleClose() {
            this.$emit('changeMessageReminder');
        },
        closeMessageModal() {
            this.visible = false; // 关闭抽屉
            this.$emit('changeMessageReminder'); // 通知父组件抽屉已关闭 
        }
    }
};
</script>

<style lang="scss" scoped>
.message-drawer {

    // 新增操作栏样式（正常分辨率）
    .message-actions-bar {
        display: flex;
        gap: 12px;
        margin-bottom: 10px;
        padding: 0 2px;

        .el-button {
            border-color: #C9D7EC;
            color: #081D3B;
            background-color: #C9D7EC;
            font-size: 14px;
        }

        ::v-deep .el-button-group {
            height: 100%;
        }


        ::v-deep .el-dropdown .el-button {
            height: 100%;
            color: #606266;
            background-color: #C9D7EC;
            border-color: #C9D7EC;
        }
    }

    .message-drawer-body {
        background-color: #fff;
        height: 100%;
        width: 100%;
        padding: 10px 14px 10px 17px;
    }

    .drawer-header {
        display: flex;
        justify-content: space-between;
        font-size: 16px;
        color: #081D3B;
        font-weight: 400;
        margin-bottom: 10px;

        span {
            margin-left: 5px;
            display: inline-block;
            min-width: 20px;
            height: 20px;
            border-radius: 4px;
            background-color: #FF6064;
            text-align: center;
            line-height: 20px;
            font-size: 14px;
            padding: 0px 5px;
        }
    }

    // 新增标签栏样式调整
    ::v-deep .el-tabs {
        .el-tabs__item {
            font-size: 14px; // 调整标签字体为14PX
            padding-right: 12px; // 适当调整内边距保持美观
        }

        .el-tabs__nav-wrap::after {
            height: 1px; // 调整下划线高度
        }
    }

    .scrollbar-body {
        height: calc(100vh - 160px);
    }

    .scrollbar-wrap {
        height: 100%;
        /* 调整滚动区域高度 */
    }

    /* 关键定位基准 */
    .message-item {
        position: relative;
        display: flex;
        flex-direction: column;
        min-height: 116px;
        text-align: left;
        padding: 12px;
        margin-bottom: 10px;
        background: #F1F5FC;
        border-radius: 3px;

        &.unread::before {
            content: '';
            position: absolute;
            top: 0;
            left: 0;
            border-top: 8px solid #FF6064;
            /* 红色直角边 */
            border-left: 8px solid #FF6064;
            border-right: 8px solid transparent;
            /* 透明斜边 */
            border-bottom: 8px solid transparent;
            border-radius: 3px 0 0 0;
            /* 贴合左上角3px圆角 */
        }

        &:last-child {
            margin-bottom: 0;
        }

        .message-time {
            color: #081D3B;
            font-size: 14px;
        }

        .message-content {
            font-weight: 400;
            flex-grow: 1;
            color: #081D3B;
            font-size: 14px;
            margin-bottom: 8px;
        }

        .message-actions {
            display: flex;
            justify-content: flex-end;

            .mark-button {
                font-size: 14px;
                color: #081D3B;
                // width: 46PX;
                // height: 28PX;
                background-color: #C9D7EC;
            }
        }
    }
}

@media (max-width: 412px) {
    .message-drawer {

        // 小屏幕操作栏样式
        .message-actions-bar {
            gap: 8px;
            margin-bottom: 8px;

            .el-button {
                font-size: 12PX;
            }

            ::v-deep.el-button-group .el-dropdown__icon {
                font-size: 14PX;
            }



            ::v-deep .el-dropdown .el-button {
                font-size: 14PX !important;
                height: 100%;
                color: #081D3B;
                font-weight: 400;
                background-color: #C9D7EC;
                border-color: #C9D7EC;
            }

            .el-dropdown .el-button {
                color: #081D3B;
                background-color: #C9D7EC;
            }
        }

        .message-drawer-body {
            background-color: #fff;
            height: 100%;
            width: 100%;
            padding: 10PX 14PX 10PX 17PX;
        }

        .drawer-header {
            display: flex;
            justify-content: space-between;
            font-size: 16PX;
            color: #081D3B;
            font-weight: 400;
            margin-bottom: 10PX;

            span {
                margin-left: 5PX;
                display: inline-block;
                min-width: 20PX;
                height: 20PX;
                border-radius: 4PX;
                background-color: #FF6064;
                text-align: center;
                line-height: 20PX;
                font-size: 14PX;
                padding: 0px 5PX;
            }
        }

        // 新增标签栏样式调整
        ::v-deep .el-tabs {
            .el-tabs__item {
                font-size: 14PX; // 调整标签字体为14PX
                padding-right: 12PX; // 适当调整内边距保持美观
            }

            .el-tabs__nav-wrap::after {
                height: 1PX; // 调整下划线高度
            }
        }

        .scrollbar-body {
            height: calc(100vh - 120PX);
        }

        .scrollbar-wrap {
            height: 100%;
            /* 调整滚动区域高度 */
        }

        .message-list {}

        /* 关键定位基准 */
        .message-item {
            position: relative;
            display: flex;
            flex-direction: column;
            min-height: 116PX;
            text-align: left;
            padding: 12PX;
            margin-bottom: 10PX;
            background: #F1F5FC;
            border-radius: 3PX;

            &.unread::before {
                content: '';
                position: absolute;
                top: 0;
                left: 0;
                border-top: 8PX solid #FF6064;
                /* 红色直角边 */
                border-left: 8PX solid #FF6064;
                border-right: 8PX solid transparent;
                /* 透明斜边 */
                border-bottom: 8PX solid transparent;
                border-radius: 3PX 0 0 0;
                /* 贴合左上角3px圆角 */
            }

            &:last-child {
                margin-bottom: 0;
            }

            .message-time {
                color: #081D3B;
                font-size: 14PX;
            }

            .message-content {
                font-weight: 400;
                flex-grow: 1;
                color: #081D3B;
                font-size: 14PX;
                margin-bottom: 8PX;
            }

            .message-actions {
                display: flex;
                justify-content: flex-end;

                .mark-button {
                    font-size: 14PX;
                    color: #081D3B;
                    // width: 46PX;
                    // height: 28PX;
                    background-color: #C9D7EC;
                }
            }
        }
    }

    ::v-deep .el-dropdown-menu__item {
        font-size: 14PX !important;
    }
}
</style>