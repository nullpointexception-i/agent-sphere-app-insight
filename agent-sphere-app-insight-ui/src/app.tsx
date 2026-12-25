import './public-path';
// Register Chinese month and weekday names used by Ant Design's month picker.
import 'dayjs/locale/zh-cn';
import { App, ConfigProvider } from 'antd';
import type { ReactNode } from 'react';

/**
 * Design baseline (2026-12-22 review): antd default 14px type scale. The compact
 * 12px scale read too tight; align with the design spec fontSize 14 / SM 12.
 */
export function rootContainer(container: ReactNode) {
  return (
    <ConfigProvider theme={{ token: { fontSize: 14, fontSizeSM: 12 } }}>
      <App>{container}</App>
    </ConfigProvider>
  );
}
