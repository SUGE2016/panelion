<script setup lang="ts">
import {componentLocale} from './shared/i18n'
import IdentityPage from './app/auth/IdentityPage.vue'
</script>
<template><el-config-provider :locale="componentLocale"><IdentityPage/></el-config-provider></template>
