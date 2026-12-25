# Raw-row drills are readable by every authenticated tenant user; the detail-role gate is retired

Spec §8 and delivery tickets 09/14/17/18 originally guarded cost/expense/order/after-sales raw rows behind four fail-closed role allowlists (`insight.security.*-detail-roles`, empty = deny), while aggregate values stayed public. We decided to retire that gate across all three read surfaces that share it — the ledger drill modal, the pack-metrics cost/expense evidence rows, and the monthly-report cost/expense/order rankings — so any authenticated user of a tenant can drill to that tenant's source rows. The product judgment is that raw-row drill should not be role-restricted; guarding the same rows at one entry point but not another is inconsistent, and a half-removed gate is the hardest state to maintain. Authentication, tenant row-level isolation, and MCP service-token validation are unchanged.

## Considered Options

- **Keep the gate and configure `INSIGHT_*_DETAIL_ROLES` per environment**: the minimal fix for the local self-test 400. Rejected; the intent is no restriction as product behavior, not a local-only divergence from production.
- **Keep the mechanism but default-allow (empty = allow, env can re-gate)**: rejected; it leaves a default-open trap and half a mechanism alive. Re-gating should be a deliberate code change with a superseding ADR, not a dormant switch.
- **Remove only the ledger drill gate**: rejected; the same cost/expense/order rows would remain gated in evidence and report rankings — security theater.

## Consequences

- Reverses spec §8 and the unauthorized-401/403 acceptance assertions in tickets 09/14/17/18; the corresponding denial tests become positive assertions that any role can read the rows. Cross-tenant and unauthenticated denial tests stay.
- Confidentiality of raw rows now rests on authentication plus tenant isolation only; every tenant role (including DEMO) can see cost/expense/order source rows.
- The four `INSIGHT_*_DETAIL_ROLES` env vars, the `@Value` fields, the gate checks, and the `gate` drill metadata are removed; runbook and API docs are updated. Re-introducing gating requires code and a new ADR that supersedes this one.
