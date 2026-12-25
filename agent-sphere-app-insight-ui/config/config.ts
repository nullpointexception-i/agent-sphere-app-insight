import { defineConfig } from '@umijs/max';

export default defineConfig({
  npmClient: 'npm',
  esbuildMinifyIIFE: true,
  base: '/apps/insight/',
  // Relative assets let qiankun resolve entry scripts against the URL it fetched
  // (path or dedicated subdomain); Umi rejects "./" in dev, where the dev server
  // already serves under base.
  publicPath: process.env.NODE_ENV === 'production' ? './' : '/apps/insight/',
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
  // Resolve chunk URLs at runtime from qiankun's injected public path so the
  // same image can mount under /apps/<key>, a subdomain, or any host path.
  runtimePublicPath: {},
  routes: [
    { path: '/', component: 'index' },
    { path: '/profit', component: 'profit' },
    { path: '/worklist', component: 'worklist' },
    { path: '/opportunities', component: 'opportunities' },
    { path: '/deepseek', component: 'deepseek' },
    { path: '/ask', component: 'ask' },
    { path: '/metrics', component: 'metrics' },
    { path: '/reports', component: 'reports' },
    { path: '/knowledge', component: 'knowledge' },
    { path: '/trusted', component: 'trusted' },
    { path: '/findings', component: 'findings' },
    { path: '/scenarios', component: 'scenarios' },
    { path: '/skills', component: 'skills' },
    { path: '/readiness', component: 'readiness' },
    { path: '/datasources', component: 'datasources' },
    { path: '/model', component: 'dataModel' },
    { path: '/actions', component: 'actions' },
    { path: '/analysis/:id', component: 'analysis' },
    { path: '/proposals', component: 'proposals' },
    { path: '/plans', component: 'plans' },
    { path: '/reviews', component: 'reviews' },
    { path: '/trace', component: 'trace' },
    { path: '/deliveries', component: 'deliveries' },
    { path: '/budgets', component: 'budgets' },
    { path: '/cashflow', component: 'cashflow' },
    { path: '/strategy', component: 'strategy' },
    { path: '/department', component: 'department' },
    { path: '/chat', redirect: '/ask' },
    { path: '/jobs', component: 'jobs' },
    { path: '/settings', component: 'settings' },
    { path: '/audit', component: 'audit' },
  ],
  proxy: {
    '/industry/insight': {
      target: process.env.INSIGHT_PROXY_TARGET || 'http://localhost:8082',
      changeOrigin: true,
      pathRewrite: { '^/industry/insight': '' },
      // The dev compression layer stalls on large proxied bodies when the
      // client advertises encodings; keep identity end to end (SSE rule).
      onProxyReq: (proxyReq) => {
        proxyReq.removeHeader('accept-encoding');
        proxyReq.setHeader('cache-control', 'no-transform');
      },
    },
  },
});
