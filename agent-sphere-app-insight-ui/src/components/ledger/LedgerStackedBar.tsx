import { BarChart } from 'echarts/charts';
import {
  GridComponent,
  LegendComponent,
  TooltipComponent,
} from 'echarts/components';
import * as echarts from 'echarts/core';
import { CanvasRenderer } from 'echarts/renderers';
import { useEffect, useRef } from 'react';
import type { LedgerTopicChart } from '@/services/insight';

echarts.use([
  BarChart,
  GridComponent,
  TooltipComponent,
  LegendComponent,
  CanvasRenderer,
]);

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

const COMPONENT_COLOR: Record<string, string> = {
  材料: '#1677ff',
  人工: '#13c2c2',
  制费: '#722ed1',
};
const FALLBACK = ['#1677ff', '#13c2c2', '#722ed1', '#faad14'];

/** Per-product stacked unit-cost bars with a total label on top, per design. */
export function LedgerStackedBar({ chart, onSelect }: Props) {
  const ref = useRef<HTMLDivElement>(null);
  const instance = useRef<echarts.ECharts | null>(null);
  const select = useRef(onSelect);
  select.current = onSelect;
  const chartRef = useRef(chart);
  chartRef.current = chart;

  useEffect(() => {
    if (!ref.current) return;
    const inst = echarts.init(ref.current);
    instance.current = inst;
    inst.on('click', () => select.current(chartRef.current.drill));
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
  }, [chart]);

  return <div ref={ref} style={{ width: '100%', height: 280 }} />;
}

function buildOption(chart: LedgerTopicChart): echarts.EChartsCoreOption {
  const cells = chart.matrix ?? [];
  const products = Array.from(new Set(cells.map((c) => c.rowKey)));
  const components = Array.from(new Set(cells.map((c) => c.colKey)));
  const cellValue = (product: string, component: string) =>
    cells.find((c) => c.rowKey === product && c.colKey === component)?.value ??
    0;
  const totals = products.map((p) =>
    components.reduce((acc, comp) => acc + cellValue(p, comp), 0),
  );
  const series = components.map((comp, ci) => ({
    name: comp,
    type: 'bar' as const,
    stack: 'unit',
    barMaxWidth: 26,
    itemStyle: {
      color: COMPONENT_COLOR[comp] ?? FALLBACK[ci % FALLBACK.length],
    },
    data: products.map((p) => Number(cellValue(p, comp).toFixed(2))),
    label:
      ci === components.length - 1
        ? {
            show: true,
            position: 'top' as const,
            fontSize: 11,
            color: 'rgba(0,0,0,.65)',
            formatter: (p: { dataIndex: number }) =>
              totals[p.dataIndex].toFixed(2),
          }
        : { show: false },
  }));
  return {
    grid: { left: 8, right: 16, top: 32, bottom: 40, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { bottom: 0, left: 0, itemWidth: 12, itemHeight: 8 },
    xAxis: {
      type: 'category',
      data: products,
      axisLabel: { color: 'rgba(0,0,0,.45)', fontSize: 11 },
      axisLine: { lineStyle: { color: '#d9d9d9' } },
      axisTick: { show: false },
    },
    yAxis: {
      type: 'value',
      axisLabel: { color: 'rgba(0,0,0,.45)', fontSize: 11 },
      splitLine: { lineStyle: { color: '#f0f0f0' } },
    },
    series,
  };
}
