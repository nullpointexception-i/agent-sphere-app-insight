import { useIntl } from '@umijs/max';
import { BarChart, LineChart } from 'echarts/charts';
import {
  GridComponent,
  LegendComponent,
  TooltipComponent,
} from 'echarts/components';
import * as echarts from 'echarts/core';
import { CanvasRenderer } from 'echarts/renderers';
import { useEffect, useRef } from 'react';
import type { LedgerTopicChart as LedgerTopicChartData } from '@/services/insight';
import { LedgerBarList } from './LedgerBarList';
import { LedgerHeatChart } from './LedgerHeatChart';
import { LedgerStackedBar } from './LedgerStackedBar';
import { monthSeriesDrill } from './ledgerDrill';

echarts.use([
  BarChart,
  LineChart,
  GridComponent,
  TooltipComponent,
  LegendComponent,
  CanvasRenderer,
]);

interface Props {
  chart: LedgerTopicChartData;
  onSelect: (drillKey: string | null, period?: string) => void;
}

const PLANBAR = 'planbar';
const DUEBAR = 'duebar';
const PLAN_BAR = '#91caff';
const OUTPUT_BAR = '#1677ff';

const MONTH_BAR_HEIGHT = 220;
const COMPARE_COLORS = ['#1677ff', '#91caff', '#d9d9d9'];
const PRIOR_BAR = '#1677ff';
const CURRENT_BAR = '#13c2c2';

/** Renders typed topic charts: bar list / heat table / two-period dual bars. */
export function LedgerTopicChart({ chart, onSelect }: Props) {
  if (chart.type === 'bar')
    return <LedgerBarList chart={chart} onSelect={onSelect} />;
  if (chart.type === 'defectbar')
    return (
      <LedgerBarList
        chart={chart}
        onSelect={onSelect}
        highlightTop
        trackHeight={12}
      />
    );
  if (chart.type === 'compare')
    return (
      <LedgerBarList
        chart={chart}
        onSelect={onSelect}
        ordered
        colors={COMPARE_COLORS}
      />
    );
  if (chart.type === 'line')
    return <LineTrend chart={chart} onSelect={onSelect} />;
  if (chart.type === 'monthbar')
    return <MonthBars chart={chart} onSelect={onSelect} />;
  if (chart.type === 'stackedbar')
    return <LedgerStackedBar chart={chart} onSelect={onSelect} />;
  if (chart.type === 'heatmap')
    return <LedgerHeatChart chart={chart} onSelect={onSelect} />;
  return <DualBarChart chart={chart} onSelect={onSelect} />;
}

function DualBarChart({ chart, onSelect }: Props) {
  const intl = useIntl();
  const pairLabels =
    chart.type === PLANBAR
      ? ['pages.metrics.topics.planLabel', 'pages.metrics.topics.outputLabel']
      : chart.type === DUEBAR
        ? [
            'pages.metrics.topics.dueOriginalLabel',
            'pages.metrics.topics.dueMetLabel',
          ]
        : null;
  const priorName = intl.formatMessage({
    id: pairLabels ? pairLabels[0] : 'pages.metrics.overview.priorMonth',
  });
  const currentName = intl.formatMessage({
    id: pairLabels ? pairLabels[1] : 'pages.metrics.overview.currentMonth',
  });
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
    inst.on('click', (params) => {
      const c = chartRef.current;
      const name = (params as { name?: string }).name;
      select.current(
        c.drillPrefix && name ? `${c.drillPrefix}-${name}` : c.drill,
      );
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
    instance.current.setOption(
      dualbarOption(chart, priorName, currentName),
      true,
    );
  }, [chart, priorName, currentName]);

  return <div ref={ref} style={{ width: '100%', height: 280 }} />;
}

const wanLabel = (value: number) =>
  Math.abs(value) >= 10000
    ? (value / 10000).toLocaleString('zh-CN', { maximumFractionDigits: 2 })
    : value.toLocaleString('zh-CN', { maximumFractionDigits: 2 });

function dualbarOption(
  chart: LedgerTopicChartData,
  priorName: string,
  currentName: string,
): echarts.EChartsCoreOption {
  const names = chart.groups.map((g) => g.name);
  const priorMap = new Map(chart.priorGroups.map((g) => [g.name, g.value]));
  const pair = chart.type === PLANBAR || chart.type === DUEBAR;
  const priorColor = pair ? PLAN_BAR : PRIOR_BAR;
  const currentColor = pair ? OUTPUT_BAR : CURRENT_BAR;
  const label = {
    show: true,
    position: 'top' as const,
    fontSize: 10,
    color: 'rgba(0,0,0,.65)',
    formatter: (p: { value: number }) => wanLabel(p.value),
  };
  return {
    grid: { left: 56, right: 24, top: 32, bottom: 48 },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { bottom: 0, left: 0, itemWidth: 12, itemHeight: 8 },
    xAxis: {
      type: 'category',
      data: names,
      axisLabel: {
        interval: 0,
        rotate: names.length > 4 ? 30 : 0,
        color: 'rgba(0,0,0,.45)',
        fontSize: 11,
      },
      axisLine: { lineStyle: { color: '#d9d9d9' } },
      axisTick: { show: false },
    },
    yAxis: {
      type: 'value',
      axisLabel: {
        formatter: (v: number) => wanLabel(v),
        color: 'rgba(0,0,0,.45)',
        fontSize: 11,
      },
      splitLine: { lineStyle: { color: '#f0f0f0' } },
    },
    series: [
      {
        name: priorName,
        type: 'bar',
        data: names.map((n) => priorMap.get(n) ?? 0),
        itemStyle: { color: priorColor, borderRadius: [2, 2, 0, 0] },
        barMaxWidth: 22,
        barGap: '36%',
        label,
      },
      {
        name: currentName,
        type: 'bar',
        data: chart.groups.map((g) => g.value),
        itemStyle: { color: currentColor, borderRadius: [2, 2, 0, 0] },
        barMaxWidth: 22,
        label,
      },
    ],
  };
}

function LineTrend({ chart, onSelect }: Props) {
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
    inst.on('click', (params: { dataIndex?: number }) => {
      const { key, period } = monthSeriesDrill(
        chartRef.current,
        params.dataIndex,
      );
      select.current(key, period);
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
    instance.current.setOption(lineOption(chart), true);
  }, [chart]);

  return <div ref={ref} style={{ width: '100%', height: 260 }} />;
}

function lineOption(chart: LedgerTopicChartData): echarts.EChartsCoreOption {
  // Percent-unit trends (defect rate) plot ratio*100; amount trends plot 万元.
  const scale = chart.unit === '%' ? 100 : 1 / 10000;
  const points = (chart.groups ?? []).map((g) => ({
    month: g.name.slice(5),
    value: (g.value ?? 0) * scale,
  }));
  return {
    grid: { left: 8, right: 48, top: 32, bottom: 8, containLabel: true },
    tooltip: { trigger: 'axis' },
    xAxis: {
      type: 'category',
      data: points.map((p) => p.month),
      boundaryGap: false,
      axisLine: { lineStyle: { color: '#d9d9d9' } },
      axisTick: { show: false },
      axisLabel: { color: 'rgba(0,0,0,.45)', fontSize: 11 },
    },
    yAxis: {
      type: 'value',
      splitLine: { lineStyle: { color: '#f0f0f0' } },
      axisLabel: { color: 'rgba(0,0,0,.45)', fontSize: 11 },
    },
    series: [
      {
        type: 'line',
        data: points.map((p) => Number(p.value.toFixed(2))),
        symbol: 'circle',
        symbolSize: 9,
        itemStyle: { color: '#fff', borderColor: '#1677ff', borderWidth: 2 },
        lineStyle: { color: '#1677ff', width: 2 },
        areaStyle: { color: '#e6f4ff', opacity: 0.5 },
        label: {
          show: true,
          position: 'top',
          fontSize: 11,
          color: 'rgba(0,0,0,.65)',
          formatter: (p: { value: number }) => p.value.toFixed(2),
        },
      },
    ],
  };
}

/** Trailing monthly bars (e.g. material-wait hours); a bar drills its own month. */
function MonthBars({ chart, onSelect }: Props) {
  const intl = useIntl();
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
    inst.on('click', (params: { dataIndex?: number }) => {
      const { key, period } = monthSeriesDrill(
        chartRef.current,
        params.dataIndex,
      );
      select.current(key, period);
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
    const monthLabel = (period: string) =>
      intl.formatMessage(
        { id: 'pages.metrics.topics.monthLabel' },
        { m: period.slice(5) },
      );
    instance.current.setOption(monthBarOption(chart, monthLabel), true);
  }, [chart, intl]);

  return <div ref={ref} style={{ width: '100%', height: MONTH_BAR_HEIGHT }} />;
}

function monthBarOption(
  chart: LedgerTopicChartData,
  monthLabel: (period: string) => string,
): echarts.EChartsCoreOption {
  // Amount month-bars (元) plot 万元; counting month-bars plot raw values.
  const divisor = chart.unit === '元' ? 10000 : 1;
  const points = (chart.groups ?? []).map((g) => ({
    month: monthLabel(g.name),
    value: (g.value ?? 0) / divisor,
  }));
  return {
    grid: { left: 8, right: 16, top: 32, bottom: 8, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: {
      type: 'category',
      data: points.map((p) => p.month),
      axisLine: { lineStyle: { color: '#d9d9d9' } },
      axisTick: { show: false },
      axisLabel: { color: 'rgba(0,0,0,.45)', fontSize: 11 },
    },
    yAxis: {
      type: 'value',
      min: 0,
      splitLine: { lineStyle: { color: '#f0f0f0' } },
      axisLabel: { color: 'rgba(0,0,0,.45)', fontSize: 11 },
    },
    series: [
      {
        type: 'bar',
        data: points.map((p) => p.value),
        barWidth: '44%',
        itemStyle: { color: '#1677ff', borderRadius: [3, 3, 0, 0] },
        label: {
          show: true,
          position: 'top',
          fontSize: 12,
          color: 'rgba(0,0,0,.65)',
          formatter: (p: { value: number | null }) =>
            p.value == null ? '—' : String(Number(p.value.toFixed(2))),
        },
      },
    ],
  };
}
