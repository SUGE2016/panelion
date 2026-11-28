function readBuildNumber() {
  try {
    return Number(require("./buildNumber")) || 0;
  } catch (error) {
    return 0;
  }
}

export function getBuildVersion(pkgVersion) {
  const version = pkgVersion || require("../package.json").version;
  return `v${version}.${readBuildNumber()}`;
}

export function isLegacyBrowser() {
  return typeof fetch !== "function" || typeof Promise === "undefined";
}
