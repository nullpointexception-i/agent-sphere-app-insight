import { defineConfig } from '@umijs/max';

export default defineConfig({
  npmClient: 'npm',
  esbuildMinifyIIFE: true,
  base: '/apps/insight/',
  publicPath: '/apps/insight/',
  // Memory history keeps the slave route independent from the AS host URL (the
  // host opens external apps inside a workspace drawer rather than a route).
  history: { type: 'memory' },
  locale: {
    default: 'zh-CN',
    antd: true,
    baseNavigator: false,
  },
  model: {},
  request: {},
  qiankun: { slave: {} },
  routes: [
    { path: '/', component: 'index' },
    { path: '/findings', component: 'findings' },
    { path: '/reports', component: 'reports' },
    { path: '/datasources', component: 'datasources' },
    { path: '/chat', component: 'chat' },
    { path: '/jobs', component: 'jobs' },
    { path: '/settings', component: 'settings' },
  ],
  proxy: {
    '/industry/insight': {
      target: 'http://localhost:8082',
      changeOrigin: true,
      pathRewrite: { '^/industry/insight': '' },
    },
  },
});
