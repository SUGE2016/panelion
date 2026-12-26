<script setup lang="ts">
import {computed,ref,nextTick} from 'vue'
import {Sunny,Moon,Monitor} from '@element-plus/icons-vue'
import {language,languagePreference,fontSize,tr} from '../i18n/index'
import {themePreference} from '../appearance/theme'
const languageOpen=ref(false),languageTrigger=ref<HTMLButtonElement>(),languagePanel=ref<HTMLElement>()
const open=ref(false),trigger=ref<HTMLButtonElement>(),displayPanel=ref<HTMLElement>()
const sizes=[{value:'standard',label:'标准字号',scale:1},{value:'large',label:'大字号',scale:1.15},{value:'larger',label:'特大字号',scale:1.3}]
const themes=[{value:'light' as const,label:'浅色',icon:Sunny},{value:'dark' as const,label:'深色',icon:Moon},{value:'auto' as const,label:'自动',icon:Monitor}]
const languageLabel=computed(()=>languagePreference.value==='auto'?'Auto':language.value==='zh'?'中':'EN')
const selectedTheme=computed(()=>themes.find(item=>item.value===themePreference.value)!)
const selectedSize=computed(()=>sizes.find(item=>item.value===fontSize.value)!)
const displayLabel=computed(()=>tr('显示设置')+': '+tr(selectedTheme.value.label)+' / '+tr(selectedSize.value.label))
async function closeLanguage(){languageOpen.value=false;await nextTick();languageTrigger.value?.focus()}
async function selectLanguage(value:'auto'|'zh'|'en'){languagePreference.value=value;await closeLanguage()}
async function close(){open.value=false;await nextTick();trigger.value?.focus()}
</script>
<template>
<div class="display-preferences">
 <el-popover v-model:visible="languageOpen" trigger="click" placement="bottom-end" :width="230" :show-arrow="false" @show="open=false" @after-enter="languagePanel?.querySelector<HTMLElement>('[aria-pressed=true]')?.focus()">
  <template #reference><button ref="languageTrigger" type="button" class="preference-trigger" :aria-label="'语言 / Language: '+languageLabel" :title="tr('语言')+': '+languageLabel" :aria-expanded="languageOpen" aria-haspopup="dialog" @keydown.esc.stop="closeLanguage"><svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true"><circle cx="12" cy="12" r="9"/><ellipse cx="12" cy="12" rx="4" ry="9"/><path d="M3 12h18M5 7h14M5 17h14"/></svg><span class="preference-current">{{languageLabel}}</span></button></template>
  <section ref="languagePanel" role="dialog" aria-label="语言 / Language" class="preference-options" @keydown.esc.stop="closeLanguage">
   <p>{{tr('语言')}}</p>
   <button type="button" :aria-pressed="languagePreference==='auto'" @click="selectLanguage('auto')"><span>{{tr('自动')}}<small>{{tr('跟随浏览器语言')}}</small></span><span aria-hidden="true">{{languagePreference==='auto'?'✓':''}}</span></button>
   <button type="button" lang="zh-CN" :aria-pressed="languagePreference==='zh'" @click="selectLanguage('zh')"><span>中文</span><span aria-hidden="true">{{languagePreference==='zh'?'✓':''}}</span></button>
   <button type="button" lang="en" :aria-pressed="languagePreference==='en'" @click="selectLanguage('en')"><span>English</span><span aria-hidden="true">{{languagePreference==='en'?'✓':''}}</span></button>
  </section>
 </el-popover>
 <el-popover v-model:visible="open" trigger="click" placement="bottom-end" :width="270" :show-arrow="false" @show="languageOpen=false" @after-enter="displayPanel?.querySelector<HTMLElement>('[aria-pressed=true]')?.focus()">
  <template #reference><button ref="trigger" type="button" class="preference-trigger" :aria-label="displayLabel" :title="displayLabel" :aria-expanded="open" aria-haspopup="dialog" @keydown.esc.stop="close"><el-icon aria-hidden="true"><component :is="selectedTheme.icon"/></el-icon><span class="font-symbol" :style="{fontSize:16*selectedSize.scale+'px'}" aria-hidden="true">Aa</span></button></template>
  <section ref="displayPanel" role="dialog" :aria-label="tr('显示设置')" class="preference-options" @keydown.esc.stop="close">
   <p>{{tr('颜色主题')}}</p>
   <div class="option-row"><button v-for="theme in themes" :key="theme.value" type="button" :aria-pressed="themePreference===theme.value" @click="themePreference=theme.value"><el-icon aria-hidden="true"><component :is="theme.icon"/></el-icon><span>{{tr(theme.label)}}</span><small aria-hidden="true">{{themePreference===theme.value?'✓':''}}</small></button></div>
   <p class="section-label">{{tr('字号')}}</p>
   <div class="option-row"><button v-for="size in sizes" :key="size.value" type="button" :aria-label="tr(size.label)" :aria-pressed="fontSize===size.value" @click="fontSize=size.value"><span class="font-symbol" :style="{fontSize:17*size.scale+'px'}" aria-hidden="true">Aa</span><span>{{tr(size.value==='standard'?'标准':size.value==='large'?'大':'特大')}}</span><small aria-hidden="true">{{fontSize===size.value?'✓':''}}</small></button></div>
   <small class="auto-description">{{tr('自动主题跟随系统外观')}}</small>
  </section>
 </el-popover>
</div>
</template>
<style scoped>
.display-preferences{display:flex;align-items:center;gap:2px;flex-shrink:0}
.preference-trigger{display:inline-flex;align-items:center;justify-content:center;border:0;background:transparent;color:var(--maps-muted);cursor:pointer;min-width:44px;height:44px;padding:0 7px;gap:4px;border-radius:6px;font:inherit}
.preference-trigger .el-icon{font-size:20px}.preference-trigger:hover,button[aria-expanded=true]{background:var(--maps-soft);color:var(--maps-accent)}
.font-symbol{font-family:Georgia,serif}.preference-current{font-size:11px;white-space:nowrap}
button:focus-visible{outline:2px solid var(--maps-accent);outline-offset:2px}
.preference-options{color:var(--maps-text)}.preference-options p{margin:0 8px 8px;color:var(--maps-muted);font-size:13px}
.preference-options button{display:flex;justify-content:space-between;align-items:center;gap:8px;width:100%;min-height:44px;padding:8px 12px;background:transparent;border:1px solid transparent;border-radius:6px;color:var(--maps-text);cursor:pointer;text-align:start;font:inherit}
.preference-options button:hover,.preference-options button[aria-pressed=true]{background:var(--maps-soft)}
.preference-options button[aria-pressed=true]{border-color:var(--maps-accent);font-weight:600}
.preference-options small{display:block;font-size:12px;color:var(--maps-muted);min-height:14px}
.option-row{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:5px}
.option-row button{flex-direction:column;padding:10px 2px;gap:4px;min-width:0;font-size:13px}
.option-row .el-icon{font-size:20px}.preference-options .section-label{margin-top:18px}.auto-description{margin:12px 6px 0}
</style>
