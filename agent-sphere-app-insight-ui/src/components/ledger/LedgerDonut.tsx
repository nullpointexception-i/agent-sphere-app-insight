import { ArrowRightOutlined } from '@ant-design/icons';
import { useIntl } from '@umijs/max';
import { Typography } from 'antd';
import { PieChart } from 'echarts/charts';
import { TooltipComponent } from 'echarts/components';
import * as echarts from 'echarts/core';
import { CanvasRenderer } from 'echarts/renderers';
import { useEffect, useRef } from 'react';
import type { LedgerTopicChart } from '@/services/insight';

echarts.use([PieChart, TooltipComponent, CanvasRenderer]);

/** Design donut palette (frozen from the mockup legend dots). */
const PALETTE = [
  '#1677ff',
  '#13c2c2',
  '#722ed1',
  '#faad14',
  '#52c41a',
  '#fa8c16',
  '#eb2f96',
  '#91caff',
];
const CENTER_FONT = 22;

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
  size?: number;
}

/** Ring chart with an HTML center total and a clickable HTML legend, per design. */
export function LedgerDonut({ chart, onSelect, size = 180 }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const ref = useRef<HTMLDivElement>(null);
  const select = useRef(onSelect);
  select.current = onSelect;
  const chartRef = useRef(chart);
  chartRef.current = chart;
  const total = chart.groups.reduce((acc, g) => acc + (g.value ?? 0), 0);
  const isAmount = chart.unit
    ? chart.unit === '元' && total >= 10000
    : total >= 10000;
  const colors = chart.colors ?? PALETTE;
  const centerValue = isAmount
    ? (total / 10000).toFixed(2)
    : total.toLocaleString('zh-CN', { maximumFractionDigits: 2 });
  const centerUnit = isAmount ? t('wanYuan') : (chart.unit ?? '');

  useEffect(() => {
    if (!ref.current) return;
    const inst = echarts.init(ref.current);
    inst.setOption({
      tooltip: { trigger: 'item' },
      series: [
        {
          type: 'pie',
          radius: ['58%', '80%'],
          center: ['50%', '50%'],
          label: { show: false },
          labelLine: { show: false },
          data: chart.groups.map((g, i) => ({
            name: g.name,
            value: g.value,
            itemStyle: { color: colors[i % colors.length] },
          })),
        },
      ],
    });
    inst.on('click', (params: { dataIndex?: number }) => {
      const c = chartRef.current;
      const key =
        params.dataIndex != null ? c.groupDrills?.[params.dataIndex] : null;
      select.current(key || c.drill);
    });
    const onResize = () => inst.resize();
    globalThis.addEventListener('resize', onResize);
    return () => {
      globalThis.removeEventListener('resize', onResize);
      inst.dispose();
    };
  }, [chart]);

  return (
    <div
      style={{
        display: 'flex',
        gap: 28,
        alignItems: 'center',
        justifyContent: 'center',
        flexWrap: 'wrap',
      }}
    >
      <div
        style={{
          position: 'relative',
          width: size,
          height: size,
          flex: 'none',
        }}
      >
        <div ref={ref} style={{ width: '100%', height: '100%' }} />
        <div
          style={{
            position: 'absolute',
            inset: 0,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'center',
            pointerEvents: 'none',
          }}
        >
          <b
            style={{
              fontSize: CENTER_FONT,
              fontVariantNumeric: 'tabular-nums',
            }}
          >
            {centerValue}
          </b>
          {centerUnit ? (
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              {centerUnit}
            </Typography.Text>
          ) : null}
        </div>
      </div>
      <div style={{ fontSize: 13 }}>
        {chart.groups.map((g, i) => {
          const pct = total > 0 ? ((g.value / total) * 100).toFixed(2) : '0.00';
          const val = isAmount
            ? `${(g.value / 10000).toFixed(2)}${t('wanYuan')}`
            : `${g.value.toLocaleString('zh-CN', { maximumFractionDigits: 2 })}${chart.unit ?? ''}`;
          return (
            <button
              type="button"
              key={g.name}
              onClick={() => onSelect(chart.groupDrills?.[i] || chart.drill)}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 6,
                marginBottom: 8,
                cursor: 'pointer',
                width: '100%',
                border: 'none',
                background: 'none',
                padding: 0,
                font: 'inherit',
                textAlign: 'left',
              }}
            >
              <i
                style={{
                  width: 8,
                  height: 8,
                  borderRadius: '50%',
                  background: colors[i % colors.length],
                  flex: 'none',
                }}
              />
              <span>{g.name}</span>
              <Typography.Text type="secondary">
                {val} · {pct}%
              </Typography.Text>
              <ArrowRightOutlined
                style={{
                  fontSize: 12,
                  color: 'rgba(0,0,0,.45)',
                  transform: 'rotate(-45deg)',
                }}
              />
            </button>
          );
        })}
      </div>
    </div>
  );
}
