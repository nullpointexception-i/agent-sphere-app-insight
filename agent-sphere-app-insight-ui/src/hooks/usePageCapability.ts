import { useEffect, useState } from 'react';
import { getPageCapability, type PageCapability } from '@/services/insight';
import { useShell } from '@/shell/context';

/** Loads the runtime readiness state for one pack page. */
export function usePageCapability(pageKey: string) {
  const shell = useShell();
  const token = shell.getToken();
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const [capability, setCapability] = useState<PageCapability | null>(null);

  useEffect(() => {
    if (!token) return;
    let active = true;
    getPageCapability(token, pageKey, packCode)
      .then((value) => {
        if (active) setCapability(value);
      })
      .catch(() => {
        if (active) setCapability(null);
      });
    return () => {
      active = false;
    };
  }, [token, pageKey, packCode]);

  return capability;
}
