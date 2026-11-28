# agent-sphere-app-insight

经营分析行业应用：作为 qiankun 子应用嵌入 AgentSphere，使用 AS 的登录、用户与租户，不维护本地账号体系。

## 能力

| 模块 | 状态 |
|---|---|
| 身份（AS token + introspect，60s 缓存，fail closed） | ✅ |
| Excel 预览 / 导入 / 字段映射编辑 | ✅ |
| 指标 REV / GM / CONTRIB / OTD / AR | ✅ |
| 规则 D01 / D02 / D06 + 证据链 + 状态流转 | ✅ |
| 报告 JSON / HTML / 导出 | ✅ |
| 后台任务（DB 队列 + `SKIP LOCKED` + 有界线程池） | ✅ |
| JDBC 只读数据源同步 | ✅ |
| 数据质量检查（空值率 / 重复键） | ✅ |
| 审计日志 | ✅ |
| MCP 只读工具（指标 / 发现 / 报告） | ✅ |
| Chat 页面（直连 AS chat-session + SSE） | ✅ 代码完成，待真实 AS 联调 |
| k8s / CI / Dockerfile | ✅ 骨架 |

详细接口见 `docs/api.md`，部署与排障见 `docs/runbook.md`。

## 结构

```
agent-sphere-app-insight/          # 后端（单 Maven 模块）
  src/main/java/com/buukle/agent/insight/
    common/ config/ infra/ security/ mcp/
    module/{dataset,metric,finding,report,job,datasource,audit,ai}
  agent-docker-middleware/         # 本地 Postgres + Redis
  packs/operations/                # 指标/规则/报告/知识 YAML
agent-sphere-app-insight-ui/       # 前端（React 19 + Umi 4 + qiankun slave）
  config/ src/pages/ src/components/ src/contracts/ src/locales/ src/services/ src/shell/
k8s/                               # 部署清单
.github/                           # CI
docs/                              # API 与运维文档
```

## 本地启动

```bash
# 中间件：Postgres 5434 / Redis 6381 / pgAdmin 5052
cd agent-sphere-app-insight/agent-docker-middleware
docker compose up -d

# 后端 :8082
cd ../agent-sphere-app-insight
mvn install -DskipTests
mvn spring-boot:run

# 前端 :8001（路由 base 为 /apps/insight/）
cd ../../agent-sphere-app-insight-ui
npm install
npm run dev
# 打开 http://localhost:8001/apps/insight/
```

后端环境变量：

- 数据库：`INSIGHT_DB_HOST` / `INSIGHT_DB_PORT` / `INSIGHT_DB_NAME` / `INSIGHT_DB_USERNAME` / `INSIGHT_DB_PASSWORD`
- AS 身份：`AS_BASE_URL`、`AS_SERVICE_TOKEN`、`AS_HMAC_SECRET`
- MCP：`INSIGHT_SERVICE_TOKEN`、`INSIGHT_HMAC_SECRET`
- 任务轮询：`INSIGHT_JOB_POLL_MS`（默认 3000）
- JDBC 数据源密码：由数据源配置里的 `passwordEnv` 指向环境变量，不入库

## 校验

```bash
# 后端
cd agent-sphere-app-insight
mvn test

# 前端
cd agent-sphere-app-insight-ui
npm run biome
npm run lint
npm test
npm run build
```

## 与 AS 的契约

- 身份：AS 不透明 token + `POST /api/v1/auth/introspect`，60s 缓存，fail closed。
- 前端：qiankun `AsShellProps`；Chat 直连 AS（`chat-session → runtime chat → SSE`）。
- 工具：本服务是 MCP Server，AS Agent 调用时带服务令牌 + 用户/租户头 + HMAC。
- 任务：AS 触发的长任务进入 `insight_job`，由本服务进程内执行，不另起 worker。
- 契约：前后端各自维护类型与 fixtures，不做跨 repo 包依赖。

更多约定见 `AGENTS.md`。
