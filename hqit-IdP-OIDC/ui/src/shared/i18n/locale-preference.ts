export type SupportedLanguage = 'zh' | 'en'
export type LanguagePreference = 'auto' | SupportedLanguage
export const defaultLanguage: SupportedLanguage = 'zh'

export function readLanguagePreference(value: string | null): LanguagePreference {
  return value === 'zh' || value === 'en' ? value : 'auto'
}

export function resolveLanguage(preference: LanguagePreference, browserLanguages: readonly string[]): SupportedLanguage {
  if (preference !== 'auto') return preference
  for (const tag of browserLanguages) {
    const primary = tag.trim().toLowerCase().split(/[-_]/)[0]
    if (primary === 'zh' || primary === 'en') return primary
  }
  return defaultLanguage
}
