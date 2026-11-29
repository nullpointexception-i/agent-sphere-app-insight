import { useIntl } from '@umijs/max';
import { Alert } from 'antd';
import type { PageCapability } from '@/services/insight';

/** Shows the missing capabilities and the next action for a page. */
export function PageCapabilityAlert({
  capability,
}: {
  capability: PageCapability | null;
}) {
  const intl = useIntl();
  if (!capability || capability.available) return null;
  const missing = (capability.missing ?? []).join(' / ') || '-';
  const description = [
    intl.formatMessage({ id: 'pages.capability.missing' }, { missing }),
    capability.nextAction
      ? intl.formatMessage(
          { id: 'pages.capability.next' },
          { next: capability.nextAction },
        )
      : '',
  ]
    .filter(Boolean)
    .join(' ');
  return (
    <Alert
      type="info"
      showIcon
      style={{ marginBottom: 16 }}
      title={intl.formatMessage({ id: 'pages.capability.title' })}
      description={description}
    />
  );
}
