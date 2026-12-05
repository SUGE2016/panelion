import {computed,ref,watch} from 'vue'
import {readThemePreference,resolveTheme} from './theme-preference'
export const themePreference=ref(readThemePreference(localStorage.getItem('maps.theme')))
const system=window.matchMedia('(prefers-color-scheme: dark)')
const systemDark=ref(system.matches)
export const resolvedTheme=computed(()=>resolveTheme(themePreference.value,systemDark.value))
function changed(event:MediaQueryListEvent){systemDark.value=event.matches}
system.addEventListener('change',changed)
watch(themePreference,value=>localStorage.setItem('maps.theme',value),{flush:'sync'})
watch(resolvedTheme,value=>{
 document.documentElement.classList.toggle('dark',value==='dark')
 document.documentElement.dataset.theme=value
 document.documentElement.style.colorScheme=value
},{immediate:true,flush:'sync'})
if(import.meta.hot)import.meta.hot.dispose(()=>system.removeEventListener('change',changed))
