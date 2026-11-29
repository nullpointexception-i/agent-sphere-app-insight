import { useModel } from '@umijs/max';
import type { AsShellProps } from '@/contracts';
import { applyShellRuntime } from './runtimeConfig';

const MOCK_SHELL: AsShellProps = {
  basename: '/',
  getToken: () => '',
  getUser: () => ({ id: 0, name: 'local', tenantId: 0 }),
  getLocale: () => 'zh-CN',
  navigate: (path: string) => {
    window.history.pushState({}, '', path);
  },
  hasPermission: () => true,
  onContextChange: () => {
    // standalone mode has no host to notify
  },
  theme: {},
};

/** Reads props injected by the AgentSphere qiankun host, with a standalone fallback. */
export function useShell(): AsShellProps {
  const fromMaster = useModel('@@qiankunStateFromMaster') as
    | Partial<AsShellProps>
    | undefined;
  if (!fromMaster) {
    return MOCK_SHELL;
  }
  const merged: AsShellProps = { ...MOCK_SHELL, ...fromMaster };
  const config = (merged.appConfig ?? {}) as Record<string, unknown>;
  // Applied during render on purpose: module-level API clients read this state
  // from effects that may run before the layout's own effects.
  applyShellRuntime({
    basename: merged.basename,
    publicPath: merged.publicPath,
    apiBase: typeof config.apiBase === 'string' ? config.apiBase : undefined,
    asBaseUrl:
      typeof config.asBaseUrl === 'string' ? config.asBaseUrl : undefined,
  });
  return merged;
}
