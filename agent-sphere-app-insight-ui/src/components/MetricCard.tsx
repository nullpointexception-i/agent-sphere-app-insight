import { Card, Statistic } from 'antd';

export interface MetricCardProps {
  title: string;
  value: number | null;
  suffix?: string;
  precision?: number;
}

export function MetricCard({
  title,
  value,
  suffix,
  precision,
}: MetricCardProps) {
  return (
    <Card size="small">
      {value === null ? (
        <Statistic title={title} value="-" />
      ) : (
        <Statistic
          title={title}
          value={value}
          suffix={suffix}
          precision={precision}
        />
      )}
    </Card>
  );
}
