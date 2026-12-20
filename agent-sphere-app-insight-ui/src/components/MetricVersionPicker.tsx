import { useIntl } from '@umijs/max';
import { Select, Space, Typography } from 'antd';
import { useMetricPeriod, usePeriod } from '@/context/PeriodContext';

export function MetricVersionPicker() {
  const intl = useIntl();
  const { period, loading } = usePeriod();
  const { versions, version, chooseVersion } = useMetricPeriod();
  const label = intl.formatMessage({ id: 'pages.metrics.resultVersion' });
  return (
    <Space wrap>
      <Typography.Text>
        {period} · {label}
      </Typography.Text>
      <Select
        aria-label={label}
        loading={loading}
        value={version?.id}
        onChange={chooseVersion}
        style={{ minWidth: 300 }}
        placeholder={intl.formatMessage({ id: 'pages.metrics.pickVersion' })}
        options={versions.map((item) => ({
          value: item.id,
          label: `#${item.id} · ${item.version} · ${item.asOf}`,
        }))}
      />
    </Space>
  );
}
