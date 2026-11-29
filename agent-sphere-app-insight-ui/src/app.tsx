import './public-path';
import { ConfigProvider } from 'antd';
import type { ReactNode } from 'react';

/**
 * Insight runs inside the AS workspace, whose modules use a compact 12px base
 * type scale. Align antd components with the host instead of the 14px default.
 */
export function rootContainer(container: ReactNode) {
  return (
    <ConfigProvider theme={{ token: { fontSize: 12, fontSizeSM: 11 } }}>
      {container}
    </ConfigProvider>
  );
}
