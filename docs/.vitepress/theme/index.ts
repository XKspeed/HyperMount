import DefaultTheme from "vitepress/theme";
import { onMounted } from "vue";
import { useData } from "vitepress";
import "./style/var.css";

const FALLBACK_URL = "https://github.com/XKspeed/HyperMount/releases/latest";

/**
 * GitHub 直链 → Gitee 同形直链（和 App 内 Mirrors.kt 同一套映射规则）。
 * 官网「走镜像下载」走这里：国内源直接下载，不再绕 gh-proxy 之类的第三方代理。
 * 非本项目地址原样返回，避免拼出死链。
 */
function toGitee(url: string): string {
  const GH = "https://github.com/XKspeed/HyperMount/";
  const GITEE = "https://gitee.com/xzj3212/HyperMount/";
  return url.startsWith(GH) ? GITEE + url.slice(GH.length) : url;
}

let manifest: Promise<any> | null = null;

function loadManifest(base: string) {
  if (!manifest) {
    manifest = fetch(base + "update.json", { cache: "no-cache" })
      .then((r) => (r.ok ? r.json() : null))
      .catch(() => null);
  }
  return manifest;
}

export default {
  extends: DefaultTheme,

  setup() {
    const { site } = useData();

    onMounted(async () => {
      const base = site.value.base || "/";
      const list = document.querySelectorAll<HTMLElement>("[data-version]");
      const links = document.querySelectorAll<HTMLAnchorElement>("[data-download]");
      const mirror = document.querySelectorAll<HTMLAnchorElement>("[data-mirror]");
      const modVersion = document.querySelectorAll<HTMLElement>("[data-module-version]");
      const modLinks = document.querySelectorAll<HTMLAnchorElement>("[data-module-download]");
      const modMirror = document.querySelectorAll<HTMLAnchorElement>("[data-module-mirror]");
      if (
        !list.length &&
        !links.length &&
        !mirror.length &&
        !modVersion.length &&
        !modLinks.length &&
        !modMirror.length
      )
        return;

      const info = await loadManifest(base);
      const version = info?.versionName ? "v" + info.versionName : "";
      const url = info?.url || FALLBACK_URL;

      // 模块清单缺失时（旧版 update.json）退回 Release 页 不给死链
      const mVersion = info?.moduleVersionName ? "v" + info.moduleVersionName : "";
      const mUrl = info?.moduleUrl || FALLBACK_URL;

      list.forEach((el) => {
        el.textContent = version || "最新版";
      });
      links.forEach((el) => el.setAttribute("href", url));
      mirror.forEach((el) => el.setAttribute("href", toGitee(url)));

      modVersion.forEach((el) => {
        el.textContent = mVersion || "最新版";
      });
      modLinks.forEach((el) => el.setAttribute("href", mUrl));
      modMirror.forEach((el) => el.setAttribute("href", toGitee(mUrl)));
    });
  },
};
