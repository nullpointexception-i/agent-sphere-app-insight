#!/usr/bin/env node
// End-to-end smoke checks for insight-api.
// Usage:
//   node scripts/smoke-test.mjs
//   AS_TOKEN=<opaque AS token> DATASET_VERSION_ID=<id> node scripts/smoke-test.mjs
// Environment:
//   INSIGHT_BASE_URL  default http://localhost:8082
//   AS_TOKEN          optional AS access token; enables authenticated checks
//   DATASET_VERSION_ID optional dataset version for data-dependent checks
//   AS_BASE_URL       default http://localhost:8080 (direct introspect contract check)
//   AS_SERVICE_TOKEN  default dev-service-token
//   AS_HMAC_SECRET    default dev-hmac-secret
import { createHash, createHmac } from 'node:crypto';

const baseUrl = (process.env.INSIGHT_BASE_URL ?? 'http://localhost:8082').replace(
  /\/+$/,
  '',
);
const token = process.env.AS_TOKEN;
const datasetVersionId = process.env.DATASET_VERSION_ID;

let failures = 0;

async function check(name, path, options = {}) {
  const url = `${baseUrl}${path}`;
  try {
    const response = await fetch(url, {
      ...options,
      headers: {
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...(options.headers ?? {}),
      },
    });
    const text = await response.text();
    if (!response.ok) {
      failures += 1;
      console.log(`FAIL ${name} ${response.status} ${text.slice(0, 160)}`);
      return null;
    }
    console.log(`PASS ${name}`);
    try {
      return JSON.parse(text);
    } catch {
      return text;
    }
  } catch (error) {
    failures += 1;
    console.log(`FAIL ${name} ${error.message}`);
    return null;
  }
}

await check('health', '/api/v1/insight/health');

if (!token) {
  console.log('SKIP authenticated checks (set AS_TOKEN to enable)');
} else {
  await check('me', '/api/v1/insight/me');
  await check('overview', '/api/v1/insight/overview');
  await check('metrics', '/api/v1/insight/metrics');
  await check('report templates', '/api/v1/insight/report-templates');
  await check('reports', '/api/v1/insight/reports');
  await check('datasets', '/api/v1/insight/datasets');
  await check('dataset versions', '/api/v1/insight/datasets/versions');
  await check('model summary', '/api/v1/insight/model/summary');
  await check('methods', '/api/v1/insight/methods');
  await check('scenarios', '/api/v1/insight/scenarios');
  await check('budgets', '/api/v1/insight/budgets');
  await check('actions', '/api/v1/insight/actions');
  await check('knowledge', '/api/v1/insight/knowledge');
  await check('audit', '/api/v1/insight/audit?limit=5');
  if (datasetVersionId) {
    const versionQuery = `datasetVersionId=${encodeURIComponent(datasetVersionId)}`;
    await check('metric series', `/api/v1/insight/metrics/REV/series?${versionQuery}`);
    await check(
      'metric breakdown',
      `/api/v1/insight/metrics/REV/breakdown?${versionQuery}`,
    );
    await check('quality', `/api/v1/insight/datasets/${datasetVersionId}/quality`);
    await check('readiness', `/api/v1/insight/readiness?${versionQuery}`);
    await check('strategy', `/api/v1/insight/strategy?${versionQuery}`);
    await check('trace', `/api/v1/insight/trace?${versionQuery}`);
    await check(
      'deliveries',
      `/api/v1/insight/trace/deliveries?${versionQuery}`,
    );
    await check('cashflow', `/api/v1/insight/trace/cashflow?${versionQuery}`);
  } else {
    console.log('SKIP dataset checks (set DATASET_VERSION_ID to enable)');
  }
}

// Identity contract checks against the REAL AS (not fixtures).
// Contract source: backend AGENTS.md "Identity" — required claims active,
// userId, tenantId, tenantStatus, roles, expiresAt. A reachable endpoint that
// drops a contracted field (e.g. expiresAt=null) must fail here, not in
// late acceptance.
function assertContract(name, ok, detail) {
  if (ok) {
    console.log(`PASS contract:${name}`);
  } else {
    failures += 1;
    console.log(`FAIL contract:${name} ${detail}`);
  }
}

if (token) {
  const asBaseUrl = (process.env.AS_BASE_URL ?? 'http://localhost:8080').replace(/\/+$/, '');
  const serviceToken = process.env.AS_SERVICE_TOKEN ?? 'dev-service-token';
  const hmacSecret = process.env.AS_HMAC_SECRET ?? 'dev-hmac-secret';
  const tokenHash = createHash('sha256').update(token).digest('hex');
  const timestamp = Math.floor(Date.now() / 1000);
  // Signature encoding mirrors AsIntrospectClient: hex sha256(token), base64 HMAC.
  const signature = createHmac('sha256', hmacSecret)
    .update(`${tokenHash}:${timestamp}`)
    .digest('base64');
  try {
    const response = await fetch(`${asBaseUrl}/api/v1/auth/introspect`, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${token}`,
        'X-AS-Service': 'insight',
        'X-AS-Service-Token': serviceToken,
        'X-AS-Ts': String(timestamp),
        'X-AS-Signature': signature,
      },
    });
    const claims = await response.json().catch(() => null);
    assertContract('introspect reachable', response.ok && claims, `HTTP ${response.status}`);
    if (claims) {
      assertContract('active', claims.active === true, `active=${claims.active}`);
      assertContract('userId', Boolean(claims.userId), 'userId missing');
      assertContract('tenantId', Boolean(claims.tenantId), 'tenantId missing');
      assertContract('tenantStatus', claims.tenantStatus === 'ACTIVE', `tenantStatus=${claims.tenantStatus}`);
      assertContract('roles array', Array.isArray(claims.roles), 'roles missing or not an array');
      const expiry = claims.expiresAt ? Date.parse(claims.expiresAt) : NaN;
      assertContract(
        'expiresAt future',
        Number.isFinite(expiry) && expiry > Date.now(),
        `expiresAt=${claims.expiresAt ?? 'null'} (contract requires a non-null future expiry)`,
      );
    }
  } catch (error) {
    failures += 1;
    console.log(`FAIL contract:introspect ${error.message}`);
  }
} else {
  console.log('SKIP contract checks (set AS_TOKEN to enable)');
}

if (failures > 0) {
  console.log(`${failures} check(s) failed`);
  process.exitCode = 1;
} else {
  console.log('All smoke checks passed');
}
