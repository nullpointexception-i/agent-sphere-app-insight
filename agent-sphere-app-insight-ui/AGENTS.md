# agent-sphere-app-insight-ui — qiankun slave

## Response language

- Reply in Chinese by default; use another language only when the user explicitly asks.

## Stack

- React 19, UmiJS Max 4, antd 6, TypeScript.
- qiankun slave mounted by AgentSphere at `/apps/insight/*`.
- Standalone mode uses a mock shell for local development.

## Structure

```
agent-sphere-app-insight-ui/
  config/                 Umi config (qiankun slave, routes, proxy)
  src/pages/              layout pages, analysis, data, reports, methods, scenarios
  src/components/         shared presentational components
  src/constants/          menu/page metadata
  src/contracts/          contract types + fixtures maintained in this repo
  src/locales/            zh-CN + en-US copy
  src/services/           API clients (insight-api)
  src/shell/              AsShellProps adapter + mock shell
  Dockerfile
  nginx.conf
```

## Rules

- Use only `AsShellProps`: `getToken/getUser/getTenant/getLocale/navigate/hasPermission/onContextChange`.
- History is memory-based: the AS host opens external apps inside a workspace drawer, so the slave cannot rely on the browser URL matching `basename`.
- Routes must stay under `basename`; never rewrite AS global history.
- Tokens stay in memory. Never write them to `localStorage`, `sessionStorage`, or URLs.
- Chat calls AS directly: `chat-session → messages → SSE`. This UI does not proxy SSE.
- Do not share AS stores; communicate through props/events only.
- CSS Modules only; prefix classes with `insight-`; no global selectors.
- Wrap route content in an ErrorBoundary; a failed load must not break AS.
- i18n defaults to `zh-CN`; every new key must exist in both `src/locales/zh-CN.ts` and `src/locales/en-US.ts`. Never use Chinese as `defaultMessage`; never put user-facing copy directly in TSX.
- Comments are English only.
- Contract shapes are source-maintained in `src/contracts/`; keep fixtures aligned with AS and run the E2E smoke test before release.

## Commands

```bash
cd agent-sphere-app-insight-ui
npm install
npm run dev            # :8001, open http://localhost:8001/apps/insight/
npm run biome
npm run lint
npm test
npm run build
```

- UI port: `8001` (AS/Bole use `8000`).
- Dev proxy: `/industry/insight` → `http://localhost:8082`.
- If proxying `/stream`, remove `Accept-Encoding` and set `Cache-Control: no-transform`.

## Deployment

- Image: `insight-ui`; Dockerfile at `agent-sphere-app-insight-ui/Dockerfile`.
- Ingress: `/apps/insight` → `insight-ui`.
- Build output is served by nginx with SPA fallback.
