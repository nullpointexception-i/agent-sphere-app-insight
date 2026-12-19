/**
 * Shared fetch/normalize skeleton for the sales, cost and expense ranking
 * contracts. Each domain keeps its own dimensions, metrics and group fields;
 * the rule-list validation and frozen-snapshot reading live here once.
 */

export interface RankingRuleSpec {
  dimensions: readonly string[];
  metrics: readonly string[];
  maxLimit: number;
}

export interface RankingRuleLike {
  dimension: string;
  metricCode: string;
  limit: number;
}

export function validRuleList(
  value: unknown,
  spec: RankingRuleSpec,
): value is RankingRuleLike[] {
  return (
    Array.isArray(value) &&
    value.every(
      (rule) =>
        spec.dimensions.includes(rule?.dimension) &&
        spec.metrics.includes(rule?.metricCode) &&
        Number.isInteger(rule.limit) &&
        rule.limit >= 1 &&
        rule.limit <= spec.maxLimit,
    ) &&
    new Set(value.map((rule) => `${rule.metricCode}:${rule.dimension}`))
      .size === value.length
  );
}

export function sameRuleList(
  actual: unknown,
  requested: readonly RankingRuleLike[],
  spec: RankingRuleSpec,
) {
  return (
    validRuleList(actual, spec) &&
    actual.length === requested.length &&
    actual.every(
      (rule, index) =>
        rule.metricCode === requested[index].metricCode &&
        rule.dimension === requested[index].dimension &&
        rule.limit === requested[index].limit,
    )
  );
}

export interface RankingGroupLike {
  key: string;
  rowCount: number;
  value: number | null;
  status: 'COMPUTED' | 'NOT_CALCULABLE';
}

/** Key, row count and status/value consistency shared by every ranking group. */
export function validGroupBase(group: RankingGroupLike) {
  return (
    typeof group?.key === 'string' &&
    !!group.key.trim() &&
    Number.isSafeInteger(group.rowCount) &&
    group.rowCount > 0 &&
    ((group.status === 'COMPUTED' && Number.isFinite(group.value)) ||
      (group.status === 'NOT_CALCULABLE' && group.value == null))
  );
}

interface FrozenRankingLike {
  rule: { limit: number };
  groups: unknown[];
}

export interface RankingSnapshotSpec<Ranking extends FrozenRankingLike> {
  snapshotKey: string;
  versionKey: string;
  sourceKey: string;
  /** Metric code anchoring the release; null reads the first metric (sales). */
  factCode: string | null;
  perspective?: string;
  sourceFallbackToRelease?: boolean;
  validRules: (rankings: Ranking[]) => boolean;
  validGroup: (group: unknown) => boolean;
}

/** Reads one frozen ranking list; undefined = absent, null = present but invalid. */
export function readRankingSnapshot<Ranking extends FrozenRankingLike>(
  body: string | undefined,
  period: string,
  spec: RankingSnapshotSpec<Ranking>,
): { release: number; source: number; rankings: Ranking[] } | null | undefined {
  if (!body) return undefined;
  try {
    const snapshot = JSON.parse(body);
    const rankings: Ranking[] | undefined = snapshot[spec.snapshotKey];
    if (!rankings?.length) return undefined;
    const fact =
      spec.factCode === null
        ? snapshot.metrics?.[0]
        : snapshot.metrics?.find(
            (item: { code?: string }) => item.code === spec.factCode,
          );
    const release = fact?.datasetVersionId;
    const pinned = fact?.basis?.sourceVersionIds?.[spec.sourceKey];
    const source = spec.sourceFallbackToRelease ? (pinned ?? release) : pinned;
    if (
      period !== snapshot.period ||
      (spec.perspective !== undefined &&
        snapshot.perspective !== spec.perspective) ||
      !Number.isSafeInteger(release) ||
      release <= 0 ||
      !Number.isSafeInteger(source) ||
      source <= 0 ||
      !spec.validRules(rankings) ||
      !rankings.every(
        (item) =>
          (item as Record<string, unknown>)[spec.versionKey] === source &&
          Array.isArray(item.groups) &&
          item.groups.length > 0 &&
          item.groups.length <= item.rule.limit &&
          item.groups.every(spec.validGroup),
      )
    )
      return null;
    return { release, source, rankings };
  } catch {
    return null;
  }
}
