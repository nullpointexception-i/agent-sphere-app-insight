# Monthly report chapters are composed by a deterministic rule engine; the AS writing path is removed

The offline prototype's chapter narratives (conclusion headline, 问题分析, 改善建议) are fully deterministic: a registered rule catalog (8+1 rules with thresholds and overlap-group dedup) plus numeric interpolation over frozen facts, and its forecasts are declarative models. We decided the new pipeline computes every chapter server-side from the frozen 月报快照 plus pack-configured rules and forecast models, and deletes the AS agent-task chapter-writing path (client, gates, env switches, AS polling/retry semantics) together with the outline-suggest completions client and the old three-perspective outline workspace. Job queue, snapshot freezing, retry and cancel are retained. This supersedes ADR 0001; that file is deleted, git keeps it.

## Considered Options

- **Keep AS agent-task writing (ADR 0001)**: agent-loop narratives, but every sentence is model paraphrase next to frozen numbers, requires AS provisioning/gates/retention acceptance, and cannot guarantee the prototype's rule-exact copy. Rejected by product decision ("去掉吧").
- **Hybrid: rules for facts, AI for prose**: keeps an unverifiable prose layer and the AS dependency for marginal gain. Deferred, not built.

## Consequences

- Generation needs no AS instance or gate; a report completes from landed published data alone.
- Rule catalog, narrative dictionaries and forecast models live in pack configuration; each result keeps its formula snapshot, so copy is reproducible and auditable.
- Retry recomputes chapters after data correction/publish; MISSING_INPUT stays 待取数, never zero-filled.
