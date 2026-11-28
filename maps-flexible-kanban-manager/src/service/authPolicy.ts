/** Public login routes; registration requires the current administrator token. */
export const isPublicAuthUrl = (url: string): boolean =>
  /\/auth\/(login(?:[/?]|$)|sso(?:[/?]|$))/.test(url)
