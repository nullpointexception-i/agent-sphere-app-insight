# Issue tracker: Local Markdown

## Publish and fetch

- Publish locally under `.scratch/<feature-slug>/`. Create directories as needed.
- Write the spec to `spec.md` and each implementation issue to its own `issues/<NN>-<slug>.md`. Number issues from `01` within each feature.
- Fetch by path or by number within the feature. If a number is ambiguous, ask which feature it belongs to.
- For triaged issues, put `Category: bug` or `Category: enhancement` and one `Status:` near the top. See `docs/agents/triage-labels.md`.
- Append comments in order under `## Comments`.

## Wayfinding

- Keep notes, decisions and open questions in `.scratch/<effort>/map.md`. Store each decision ticket in `issues/<NN>-<slug>.md` beside the map.
- Record the question and a `Type:` of `research`, `prototype`, `grilling` or `task`. These tickets use claim and resolution states instead of triage labels.
- List dependencies as `Blocked by: 01, 02`. Pick the lowest-numbered unclaimed, unresolved ticket whose blockers are all resolved.
- Save `Status: claimed` before starting. To resolve, append `## Answer`, set `Status: resolved`, then add a summary and link under `## Decisions so far` in `map.md`.
