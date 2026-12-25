import { useIntl } from '@umijs/max';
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
import { monthSeriesDrill } from './ledgerDrill';

echarts.use([
  BarChart,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  CanvasRenderer,
]);

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null, period?: string) => void;
}

const STOCK_BAR = '#1677ff';
const SLOW_BAR = '#faad14';
const CASHBAR = 'cashbar';
const OUTFLOW_BAR = '#fa8c16';
const HEIGHT = 240;
const WAN = 10000;

const wanLabel = (value: number) =>
  Math.abs(value) >= WAN
    ? (value / WAN).toLocaleString('zh-CN', { maximumFractionDigits: 2 })
    : value.toLocaleString('zh-CN', { maximumFractionDigits: 2 });

/** Two-series monthly bars: inventory/slow (stockbar) or inflow/outflow (cashbar). */
export function LedgerStockChart({ chart, onSelect }: Props) {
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
    const cash = chart.type === CASHBAR;
    const stockName = intl.formatMessage({
      id: cash
        ? 'pages.metrics.topics.inflowLabel'
        : 'pages.metrics.topics.stockLabel',
    });
    const slowName = intl.formatMessage({
      id: cash
        ? 'pages.metrics.topics.outflowLabel'
        : 'pages.metrics.topics.slowLabel',
    });
    const monthLabel = (period: string) =>
      intl.formatMessage(
        { id: 'pages.metrics.topics.monthLabel' },
        { m: period.slice(5) },
      );
    instance.current.setOption(
      stockOption(
        chart,
        stockName,
        slowName,
        monthLabel,
        cash ? OUTFLOW_BAR : SLOW_BAR,
      ),
      true,
    );
  }, [chart, intl]);

  return <div ref={ref} style={{ width: '100%', height: HEIGHT }} />;
}

function stockOption(
  chart: LedgerTopicChart,
  stockName: string,
  slowName: string,
  monthLabel: (period: string) => string,
  secondColor: string,
): echarts.EChartsCoreOption {
  const months = (chart.groups ?? []).map((g) => monthLabel(g.name));
  const slowMap = new Map(
    (chart.priorGroups ?? []).map((g) => [g.name, g.value]),
  );
  const label = {
    show: true,
    position: 'top' as const,
    fontSize: 11,
    color: 'rgba(0,0,0,.65)',
    formatter: (p: { value: number }) => wanLabel(p.value),
  };
  return {
    grid: { left: 8, right: 16, top: 32, bottom: 40, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { bottom: 0, left: 0, itemWidth: 12, itemHeight: 8 },
    xAxis: {
      type: 'category',
      data: months,
      axisLine: { lineStyle: { color: '#d9d9d9' } },
      axisTick: { show: false },
      axisLabel: { color: 'rgba(0,0,0,.45)', fontSize: 11 },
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
        name: stockName,
        type: 'bar',
        data: (chart.groups ?? []).map((g) => g.value),
        itemStyle: { color: STOCK_BAR, borderRadius: [2, 2, 0, 0] },
        barMaxWidth: 22,
        label,
      },
      {
        name: slowName,
        type: 'bar',
        data: (chart.groups ?? []).map((g) => slowMap.get(g.name) ?? 0),
        itemStyle: { color: secondColor, borderRadius: [2, 2, 0, 0] },
        barMaxWidth: 22,
        label,
      },
    ],
  };
}
