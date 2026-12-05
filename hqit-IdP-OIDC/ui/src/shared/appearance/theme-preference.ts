export type ThemePreference='light'|'dark'|'auto'
export function readThemePreference(value:unknown):ThemePreference{return value==='light'||value==='dark'?value:'auto'}
export function resolveTheme(preference:ThemePreference,systemDark:boolean):'light'|'dark'{return preference==='auto'?(systemDark?'dark':'light'):preference}
