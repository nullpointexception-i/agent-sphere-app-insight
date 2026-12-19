# Report export HTML stays script-free; charts are server-rendered static SVG

The monthly report (经营月报) export was unstyled and its charts were minimal hand-drawn SVG; the approved style reference (a financial-analysis HTML in `docs/202612/`) achieves its look with a CSS design system plus Chart.js from a CDN. We decided to keep the export a single offline file under `CSP default-src 'none'` and reach the reference's visual quality with a full embedded CSS design system (cover, TOC, KPI cards, view blocks, styled tables, print pagination) and richer server-rendered SVG charts (axes, gridlines, value labels, palette) — no JavaScript chart library. The UI preview iframes the same HTML with `sandbox=""`, so scripts could not run there either; preview-equals-export is a product requirement.

## Considered Options

- **Inline ECharts** (embed ~1MB of JS per export, relax CSP for inline scripts): interactive tooltips, but file bloat, an XSS surface next to model-written chapter text, canvas print-fidelity issues, and the sandboxed preview iframe would have to allow scripts. Rejected.
- **CDN chart library** (the style reference's own approach): small files, but charts go blank offline or on intranets, and the sandboxed preview blocks them. Rejected.
- **Native React charts in the UI preview** (`@ant-design/plots`) plus a static export: interactive in-app, but two renderers drift apart and break WYSIWYG verification. Rejected; interactive exploration stays on the UI's metric pages.

## Consequences

- "ECharts-quality" is treated as a visual bar, not an interactivity requirement.
- Charts are drawn only from frozen comparison facts: month comparisons have at most three points, so they render as zero-based vertical bars (negatives supported), never trend lines; rankings render as horizontal bars plus the full detail table.
- Export returns the stored `html_body`, so the new template applies only to newly generated reports; archived reports keep their original rendering, consistent with snapshot (月报快照) immutability.
- All report copy stays HTML-escaped; the strict CSP is a second line of defense and must not be relaxed to accommodate styling.
