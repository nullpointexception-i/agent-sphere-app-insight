/**
 * qiankun injects the entry directory it fetched the app from; webpack keeps
 * that as the base for lazily loaded chunks. Standalone (new-window) mode
 * derives the directory from the running script so the bundle is not tied to
 * the build-time mount path.
 */
// biome-ignore lint/style/useConst: webpack replaces this magic variable at build time
declare let __webpack_public_path__: string;

declare global {
  interface Window {
    __POWERED_BY_QIANKUN__?: boolean;
    __INJECTED_PUBLIC_PATH_BY_QIANKUN__?: string;
    publicPath?: string;
  }
}

function scriptBase(): string {
  const script = document.currentScript as HTMLScriptElement | null;
  return script?.src ? new URL('.', script.src).href : '/';
}

// Umi emits `window.publicPath = injected || "./"`; "./" is relative to the
// current URL, so treat it as unset and infer from the running script instead.
const declared =
  window.publicPath && window.publicPath !== './' ? window.publicPath : null;
const injected = window.__INJECTED_PUBLIC_PATH_BY_QIANKUN__;

__webpack_public_path__ = window.__POWERED_BY_QIANKUN__
  ? (injected ?? scriptBase())
  : (declared ?? scriptBase());

export {};
