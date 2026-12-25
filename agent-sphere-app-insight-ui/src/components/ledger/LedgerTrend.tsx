import { useIntl } from '@umijs/max';
import { LineChart } from 'echarts/charts';
import {
  GridComponent,
  MarkLineComponent,
  TooltipComponent,
} from 'echarts/components';
import * as echarts from 'echarts/core';
import { CanvasRenderer } from 'echarts/renderers';
import { useEffect, useRef } from 'react';
import type { LedgerSeries } from '@/services/insight';
import { isRatio } from './ledgerFormat';

echarts.use([
  LineChart,
  GridComponent,
  TooltipComponent,
  MarkLineComponent,
  CanvasRenderer,
]);

interface Props {
  series: LedgerSeries | null;
  range: number;
  target: number | null;
  unit: string | null;
  direction: string | null;
}

/** ECharts trend line for one ledger metric with an optional target mark line. */
export function LedgerTrend({ series, range, target, unit, direction }: Props) {
  const intl = useIntl();
  // Design mockup: lower-is-better metrics label the mark line 上限, others 目标.
  const targetLabel = intl.formatMessage({
    id: `pages.metrics.overview.${direction === 'D' ? 'ceiling' : 'target'}`,
  });
  const ref = useRef<HTMLDivElement>(null);
  const chart = useRef<echarts.ECharts | null>(null);

  useEffect(() => {
    if (!ref.current) return;
    chart.current = echarts.init(ref.current);
    const onResize = () => chart.current?.resize();
    globalThis.addEventListener('resize', onResize);
    // Responsive grid changes may resize the container without a window resize.
    const observer = new ResizeObserver(onResize);
    observer.observe(ref.current);
    return () => {
      globalThis.removeEventListener('resize', onResize);
      observer.disconnect();
      chart.current?.dispose();
      chart.current = null;
    };
  }, []);

  useEffect(() => {
    if (!chart.current || !series) return;
    const points = series.points.slice(-range);
    const ratio = isRatio(unit);
    const scale = ratio ? 100 : unit === '元' ? 1 / 10000 : 1;
    const data = points.map((p) =>
      p.value == null ? null : Number((p.value * scale).toFixed(4)),
    );
    const targetScaled =
      target == null ? null : Number((target * scale).toFixed(4));
    chart.current.setOption(
      {
        grid: { left: 8, right: 16, top: 24, bottom: 8, containLabel: true },
        tooltip: {
          trigger: 'axis',
          valueFormatter: (v: unknown) =>
            v == null ? '—' : `${v}${ratio ? '%' : ''}`,
        },
        xAxis: {
          type: 'category',
          data: points.map((p) => p.period),
          boundaryGap: false,
          axisLine: { lineStyle: { color: '#d9d9d9' } },
          axisTick: { show: false },
          axisLabel: {
            color: 'rgba(0,0,0,.45)',
            fontSize: 11,
            // Short labels like the mockup: YY/MM on the first tick and year
            // boundaries, plain month otherwise; tooltip keeps the full period.
            formatter: (value: string, index: number) => {
              const month = value.slice(5);
              return index === 0 || month === '01'
                ? `${value.slice(2, 4)}/${month}`
                : month;
            },
          },
        },
        yAxis: {
          type: 'value',
          scale: true,
          splitLine: { lineStyle: { color: '#f0f0f0' } },
          axisLabel: { color: 'rgba(0,0,0,.45)', fontSize: 11 },
        },
        series: [
          {
            type: 'line',
            data,
            connectNulls: false,
            symbol: 'circle',
            symbolSize: 9,
            itemStyle: {
              color: '#fff',
              borderColor: '#1677ff',
              borderWidth: 2,
            },
            lineStyle: { color: '#1677ff', width: 2 },
            areaStyle: { color: '#e6f4ff', opacity: 0.5 },
            markLine:
              targetScaled == null
                ? undefined
                : {
                    symbol: 'none',
                    silent: true,
                    lineStyle: { color: '#faad14', type: 'dashed', width: 1.5 },
                    label: {
                      show: true,
                      position: 'insideEndTop',
                      color: '#faad14',
                      fontSize: 11,
                      formatter: `${targetLabel} ${Number(targetScaled.toFixed(2))}`,
                    },
                    data: [{ yAxis: targetScaled }],
                  },
          },
        ],
      },
      true,
    );
  }, [series, range, target, unit, targetLabel]);

  return <div ref={ref} style={{ width: '100%', height: 250 }} />;
}
