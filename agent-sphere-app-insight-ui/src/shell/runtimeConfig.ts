/**
 * Runtime layout/URLs resolved from the AS shell props.
 *
 * The sub-app may be mounted under `/apps/<key>` on the AS host, under a
 * dedicated subdomain, or opened standalone. The host is the single source of
 * truth (application record), so nothing here may be baked into the bundle.
 */
export interface InsightRuntimeConfig {
  basename: string;
  publicPath: string;
  /** Prefix of the insight API as seen from the browser. */
  apiBase: string;
  /** Absolute AS origin for cross-origin deployments; empty = same origin. */
  asBaseUrl: string;
}

const DEFAULTS: InsightRuntimeConfig = {
  basename: '/apps/insight',
  publicPath: '/apps/insight/',
  apiBase: '/industry/insight',
  asBaseUrl: '',
};

let current: InsightRuntimeConfig = { ...DEFAULTS };

function trimEnd(value: string): string {
  return value.length > 1 && value.endsWith('/') ? value.slice(0, -1) : value;
}

/** Applies values pushed by the host; undefined keys keep their defaults. */
export function applyShellRuntime(patch: Partial<InsightRuntimeConfig>) {
  current = {
    basename: patch.basename?.trim() || current.basename,
    publicPath: patch.publicPath?.trim() || current.publicPath,
    apiBase: trimEnd(patch.apiBase?.trim() || current.apiBase),
    asBaseUrl: trimEnd(patch.asBaseUrl?.trim() ?? current.asBaseUrl),
  };
}

export function getRuntimeConfig(): InsightRuntimeConfig {
  return current;
}

/** Base URL for insight-api calls. */
export function insightApiBase(): string {
  const base = trimEnd(current.apiBase);
  if (/^https?:\/\//i.test(base)) {
    return `${base}/api/v1/insight`;
  }
  // A relative apiBase only resolves inside the AS web host. Inside the desktop
  // client the shell runs from a custom scheme, so anchor it to the AS origin.
  return `${current.asBaseUrl}${base}/api/v1/insight`;
}

/** Base URL for AS runtime/session calls. */
export function asApiBase(): string {
  return current.asBaseUrl ? `${current.asBaseUrl}/api/v1` : '/api/v1';
}

export function resetRuntimeConfig() {
  current = { ...DEFAULTS };
}
