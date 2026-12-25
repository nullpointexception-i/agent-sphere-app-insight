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

const CELL_HEIGHT = 48;

/** Line x abnormal-type hours heatmap (ECharts); deeper blue means more hours. */
export function LedgerAbnormalChart({ chart, onSelect }: Props) {
  const ref = useRef<HTMLDivElement>(null);
  const instance = useRef<echarts.ECharts | null>(null);
  const select = useRef(onSelect);
  select.current = onSelect;
  const chartRef = useRef(chart);
  chartRef.current = chart;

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
      const row = rowKeys[value[1]];
      if (row) select.current(`${c.drillPrefix}-${row}`);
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
    instance.current.setOption(buildOption(chart), true);
    instance.current.resize();
  }, [chart]);

  if (rows.length === 0 || cols.length === 0) return null;
  const height = rows.length * CELL_HEIGHT + 70;
  return <div ref={ref} style={{ width: '100%', height }} />;
}

function buildOption(chart: LedgerTopicChart): echarts.EChartsCoreOption {
  const cells = chart.matrix ?? [];
  const rows = Array.from(new Set(cells.map((c) => c.rowKey)));
  const cols = Array.from(new Set(cells.map((c) => c.colKey)));
  const colName = new Map(cells.map((c) => [c.colKey, c.colName]));
  const maxHours = Math.max(...cells.map((c) => c.value ?? 0), 1);
  return {
    grid: { left: 56, right: 16, top: 40, bottom: 8 },
    tooltip: {
      formatter: (p: { value: number[] }) => {
        const row = rows[p.value[1]];
        const col = cols[p.value[0]];
        const name = `${row} / ${colName.get(col) ?? col}`;
        return `${name}: ${p.value[2].toFixed(2)}`;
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
        formatter: (col: string) => colName.get(col) ?? col,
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
        align: 'right',
      },
    },
    visualMap: {
      show: false,
      min: 0,
      max: maxHours,
      inRange: { color: ['#f5faff', '#69b1ff'] },
    },
    series: [
      {
        type: 'heatmap',
        data: cells.map((c) => ({
          value: [
            cols.indexOf(c.colKey),
            rows.indexOf(c.rowKey),
            Number((c.value ?? 0).toFixed(2)),
          ],
        })),
        itemStyle: { borderColor: '#fff', borderWidth: 3, borderRadius: 4 },
        label: {
          show: true,
          position: 'inside',
          fontSize: 12,
          color: 'rgba(0,0,0,.88)',
          formatter: (p: { value: number[] }) => p.value[2].toFixed(2),
        },
        emphasis: {
          itemStyle: { shadowBlur: 6, shadowColor: 'rgba(0,0,0,.2)' },
        },
      },
    ],
  };
}
