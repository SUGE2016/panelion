import { createI18n } from 'vue-i18n'
import { computed, ref, watch, watchEffect } from 'vue'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import en from 'element-plus/es/locale/lang/en'
import messages from './messages.json'
import sourceKeys from './source-keys.json'
import {readLanguagePreference,resolveLanguage} from './locale-preference'

function browserLanguages(){return navigator.languages?.length ? [...navigator.languages] : [navigator.language]}
export const languagePreference=ref(readLanguagePreference(localStorage.getItem('maps.language')))
const preferredLanguages=ref(browserLanguages())
export const i18n=createI18n({legacy:false,locale:resolveLanguage(languagePreference.value,preferredLanguages.value),fallbackLocale:'zh',messages})
watchEffect(()=>{i18n.global.locale.value=resolveLanguage(languagePreference.value,preferredLanguages.value)})
// Persist the user's mode; resolving Auto must never turn it into a manual choice.
watch(languagePreference,value=>localStorage.setItem('maps.language',value),{flush:'sync'})
function updateBrowserLanguages(){preferredLanguages.value=browserLanguages()}
window.addEventListener('languagechange',updateBrowserLanguages)
if(import.meta.hot)import.meta.hot.dispose(()=>window.removeEventListener('languagechange',updateBrowserLanguages))
const keys=sourceKeys as Record<string,string>
export function tr(source:unknown, values:Record<string,unknown>={}) {
  const text=String(source ?? '')
  return keys[text] ? i18n.global.t(keys[text],values) : text
}
export const language=i18n.global.locale
export const componentLocale=computed(()=>language.value==='en'?en:zhCn)
export const fontSize=ref(['standard','large','larger'].includes(localStorage.getItem('maps.font')||'')?localStorage.getItem('maps.font')!:'standard')
export function formatDate(value:string,timeZone?:string) {
  return new Intl.DateTimeFormat(language.value==='en'?'en-US':'zh-CN',{dateStyle:'medium',timeStyle:'short',...(timeZone?{timeZone}:{})}).format(new Date(value))
}
export function formatNumber(value:number) {return new Intl.NumberFormat(language.value==='en'?'en-US':'zh-CN',{maximumSignificantDigits:15}).format(value)}
watch(language,value=>{document.documentElement.lang=value==='en'?'en':'zh-CN'},{immediate:true})
watch(fontSize,value=>{localStorage.setItem('maps.font',value);document.documentElement.dataset.fontSize=value},{immediate:true})
