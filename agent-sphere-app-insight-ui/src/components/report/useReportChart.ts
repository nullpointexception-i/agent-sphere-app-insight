import { BarChart, LineChart, PieChart } from 'echarts/charts';
import {
  GridComponent,
  LegendComponent,
  TooltipComponent,
} from 'echarts/components';
import * as echarts from 'echarts/core';
import { SVGRenderer } from 'echarts/renderers';
import { useEffect, useRef } from 'react';

echarts.use([
  BarChart,
  LineChart,
  PieChart,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  SVGRenderer,
]);

/** A4-safe print chart size; screen charts follow their container width. */
export const CHART_WIDTH = 660;
export const CHART_HEIGHT = 260;

/**
 * Mounts an SVG-rendered ECharts instance with animation off. Hidden tab panes keep the
 * A4-safe default until they become visible; a resize observer then fits the chart to its
 * column. Print media resizes and flushes synchronously because zrender's rAF repaint would
 * miss the print snapshot (apache/echarts#18147).
 */
export function useReportChart(option: echarts.EChartsCoreOption | null) {
  const ref = useRef<HTMLDivElement | null>(null);
  useEffect(() => {
    const el = ref.current;
    if (!el || !option) return;
    const screenWidth = el.clientWidth || CHART_WIDTH;
    const screenHeight = el.clientHeight || CHART_HEIGHT;
    const chart = echarts.init(el, undefined, {
      renderer: 'svg',
      width: screenWidth,
      height: screenHeight,
    });
    chart.setOption({ animation: false, ...option });
    const media = window.matchMedia('print');
    const resizeToContainer = () => {
      if (media.matches) return;
      const width = el.clientWidth;
      const height = el.clientHeight;
      if (width > 0 && height > 0) chart.resize({ width, height });
    };
    const syncChartToMedia = () => {
      if (media.matches) {
        chart.resize({ width: CHART_WIDTH, height: CHART_HEIGHT });
        chart.getZr().flush();
      } else {
        resizeToContainer();
      }
    };
    const observer =
      typeof ResizeObserver === 'undefined'
        ? null
        : new ResizeObserver(resizeToContainer);
    observer?.observe(el);
    window.addEventListener('resize', resizeToContainer);
    media.addEventListener('change', syncChartToMedia);
    return () => {
      media.removeEventListener('change', syncChartToMedia);
      window.removeEventListener('resize', resizeToContainer);
      observer?.disconnect();
      chart.dispose();
    };
  }, [option]);
  return ref;
}
