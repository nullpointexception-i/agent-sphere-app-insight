import { useIntl } from '@umijs/max';
import { HeatmapChart } from 'echarts/charts';
import {
  GridComponent,
  TooltipComponent,
  VisualMapComponent,
} from 'echarts/components';
import * as echarts from 'echarts/core';
import { CanvasRenderer } from 'echarts/renderers';
import { useEffect, useRef } from 'react';
import type { LedgerTopicChart } from '@/services/insight';

echarts.use([
  HeatmapChart,
  GridComponent,
  TooltipComponent,
  VisualMapComponent,
  CanvasRenderer,
]);

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

const NEG_BG = '#fff2f0';
const NEG_TEXT = '#cf1322';
const CELL_HEIGHT = 48;

/** Product x customer margin heatmap (ECharts): blue shade by value, pink loss cells. */
export function LedgerHeatChart({ chart, onSelect }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const ref = useRef<HTMLDivElement>(null);
  const instance = useRef<echarts.ECharts | null>(null);
  const select = useRef(onSelect);
  select.current = onSelect;
  const chartRef = useRef(chart);
  chartRef.current = chart;
  const tRef = useRef(t);
  tRef.current = t;

  const rows = Array.from(new Set((chart.matrix ?? []).map((c) => c.rowKey)));
  const cols = Array.from(new Set((chart.matrix ?? []).map((c) => c.colKey)));

  useEffect(() => {
    if (!ref.current) return;
    const inst = echarts.init(ref.current);
    instance.current = inst;
    inst.on('click', (params) => {
      const c = chartRef.current;
      if (!c.drillPrefix) return;
      const data = params.data as { value?: number[] };
      const value = data?.value;
      if (!Array.isArray(value)) return;
      const rowKeys = Array.from(new Set(c.matrix.map((m) => m.rowKey)));
      const colKeys = Array.from(new Set(c.matrix.map((m) => m.colKey)));
      const row = rowKeys[value[1]];
      const col = colKeys[value[0]];
      if (row && col) select.current(`${c.drillPrefix}-${row}-${col}`);
    });
    const onResize = () => inst.resize();
    globalThis.addEventListener('resize', onResize);
    return () => {
      globalThis.removeEventListener('resize', onResize);
      inst.dispose();
      instance.current = null;
    };
  }, []);

  useEffect(() => {
    if (!instance.current) return;
    instance.current.setOption(buildOption(chart, tRef.current), true);
    instance.current.resize();
  }, [chart]);

  if (rows.length === 0 || cols.length === 0) return null;
  const height = rows.length * CELL_HEIGHT + 70;
  return <div ref={ref} style={{ width: '100%', height }} />;
}

function buildOption(
  chart: LedgerTopicChart,
  t: (key: string, values?: Record<string, string | number>) => string,
): echarts.EChartsCoreOption {
  const cells = chart.matrix ?? [];
  const rows = Array.from(new Set(cells.map((c) => c.rowKey)));
  const cols = Array.from(new Set(cells.map((c) => c.colKey)));
  const rowName = new Map(cells.map((c) => [c.rowKey, c.rowName]));
  const colName = new Map(cells.map((c) => [c.colKey, c.colName]));
  const maxPct = Math.max(
    ...cells.map((c) => Math.abs((c.value ?? 0) * 100)),
    1,
  );
  const point = (c: (typeof cells)[number]) => {
    const pct = Number(((c.value ?? 0) * 100).toFixed(2));
    return {
      value: [cols.indexOf(c.colKey), rows.indexOf(c.rowKey), pct],
    };
  };
  const positive = cells.filter((c) => (c.value ?? 0) >= 0).map(point);
  const negative = cells.filter((c) => (c.value ?? 0) < 0).map(point);
  return {
    grid: { left: 140, right: 16, top: 48, bottom: 8 },
    tooltip: {
      formatter: (p: { value: number[] }) => {
        const row = rows[p.value[1]];
        const col = cols[p.value[0]];
        const name = `${rowName.get(row) ?? row} / ${colName.get(col) ?? col}`;
        return `${name}: ${p.value[2].toFixed(2)}%`;
      },
    },
    xAxis: {
      type: 'category',
      data: cols,
      position: 'top',
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: 'rgba(0,0,0,.45)',
        fontSize: 11,
        lineHeight: 16,
        formatter: (col: string) =>
          colName.get(col) ? `${colName.get(col)}\n${col}` : col,
      },
    },
    yAxis: {
      type: 'category',
      data: rows,
      inverse: true,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: 'rgba(0,0,0,.45)',
        fontSize: 11,
        lineHeight: 16,
        align: 'right',
        formatter: (row: string) =>
          rowName.get(row) ? `${rowName.get(row)}\n${row}` : row,
      },
    },
    visualMap: [
      {
        show: false,
        min: 0,
        max: maxPct,
        seriesIndex: [0],
        inRange: { color: ['#e6f4ff', '#69b1ff'] },
      },
      {
        show: false,
        min: -maxPct,
        max: 0,
        seriesIndex: [1],
        inRange: { color: [NEG_BG, NEG_BG] },
      },
    ],
    series: [
      {
        type: 'heatmap',
        data: positive,
        itemStyle: { borderColor: '#fff', borderWidth: 3, borderRadius: 4 },
        label: {
          show: true,
          position: 'inside',
          fontSize: 12,
          color: 'rgba(0,0,0,.88)',
          formatter: (p: { value: number[] }) => `${p.value[2].toFixed(2)}%`,
        },
        emphasis: {
          itemStyle: { shadowBlur: 6, shadowColor: 'rgba(0,0,0,.2)' },
        },
      },
      {
        type: 'heatmap',
        data: negative,
        itemStyle: {
          color: NEG_BG,
          borderColor: '#fff',
          borderWidth: 3,
          borderRadius: 4,
        },
        label: {
          show: true,
          position: 'inside',
          fontSize: 12,
          color: NEG_TEXT,
          formatter: (p: { value: number[] }) =>
            t('heatLoss', { pct: `${p.value[2].toFixed(2)}%` }),
        },
        emphasis: {
          itemStyle: { shadowBlur: 6, shadowColor: 'rgba(0,0,0,.2)' },
        },
      },
    ],
  };
}
