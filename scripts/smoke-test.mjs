#!/usr/bin/env node
// End-to-end smoke checks for insight-api.
// Usage:
//   node scripts/smoke-test.mjs
//   AS_TOKEN=<opaque AS token> DATASET_VERSION_ID=<id> node scripts/smoke-test.mjs
// Environment:
//   INSIGHT_BASE_URL  default http://localhost:8082
//   AS_TOKEN          optional AS access token; enables authenticated checks
//   DATASET_VERSION_ID optional dataset version for data-dependent checks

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

if (failures > 0) {
  console.log(`${failures} check(s) failed`);
  process.exitCode = 1;
} else {
  console.log('All smoke checks passed');
}
