# In-app report view is React antd6 chapter templates with ECharts SVG; PDF comes from browser print

Wiring monthly-report generation (grilling 2026-12-24) requires the generated 经营月报 to render as reusable antd6 chapter-template components (six-component skeleton for the 11 general perspectives; D01/D06 and sector templates later), to be printable to PDF through the browser's own print, and to allow session-only narrative edits via contenteditable. We decided the report view renders the frozen 月报快照 through typed React components, charts use ECharts 5 with renderer:'svg' and animation:false, and PDF export is a print-stylesheet view (cover + all chapters expanded + per-chapter page breaks) — no server-side PDF and no HTML export for new reports. This supersedes ADR 0002 (preview-equals-export script-free HTML; in-app React charts rejected) and ADR 0004 (ECharts confined to metric-performance); both files are deleted, git keeps them.

## Considered Options

- **Keep the single script-free HTML renderer (ADR 0002)**: WYSIWYG preview=export, but cannot satisfy typed antd6 template components, in-place narrative editing, or browser-print PDF of the interactive view. Rejected by product decision.
- **Server-side PDF generation**: adds a rendering dependency and a second layout to keep aligned; a 29-scenario/31-PDF empirical study (`.scratch/monthly-report-generation-20261224/findings-echarts-print.md`) proved browser print suffices. Rejected.
- **ECharts canvas renderer**: prints as ~96×DPI raster (blurry when zoomed) and hidden-tab init is fragile; SVG prints as true vector and behaves identically across Chromium/Firefox. Rejected for reports.
- **@ant-design/plots for report charts** (the 12-21 design draft's suggestion): user chose ECharts for the React report view; plots stays only where already used.

## Consequences

- Print-safe chart setup is mandatory: explicit init width/height (≤ A4 printable width), instances not destroyed on tab switch, matchMedia('print') → resize() + getZr().flush() (plain resize in beforeprint is proven ineffective), print CSS expands all chapters and sets break-inside:avoid on chart containers.
- Narrative edits are session-only (contenteditable on text blocks); frozen facts, charts, tables and titles are never editable; the calc-methods modal and drills always read frozen facts; reload restores frozen narrative. No revision persistence, badge or audit.
- Metric-performance keeps its existing ECharts usage; the tree-shaken per-chart import convention continues.
- Legacy HTML export/iframe preview disappears with the legacy model (ADR 0009).
