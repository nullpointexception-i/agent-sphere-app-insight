import { useModel } from '@umijs/max';
import type { AsShellProps } from '@/contracts';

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
  return { ...MOCK_SHELL, ...fromMaster };
}
