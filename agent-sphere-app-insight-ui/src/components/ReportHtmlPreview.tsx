import { useIntl } from '@umijs/max';
import { Button, Space } from 'antd';

interface Props {
  html: string;
  title: string;
}

// Revoke the blob URL only after the new tab has had time to load it.
const BLOB_REVOKE_DELAY_MS = 60_000;

/**
 * Sandboxed preview of the exact export HTML (preview equals export). The
 * full-report window opens the same static document via a blob URL; no tokens
 * or credentials are involved.
 */
export function ReportHtmlPreview({ html, title }: Props) {
  const intl = useIntl();
  const openFull = () => {
    const blob = new Blob([html], { type: 'text/html;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    window.open(url, '_blank', 'noopener');
    setTimeout(() => URL.revokeObjectURL(url), BLOB_REVOKE_DELAY_MS);
  };
  return (
    <Space orientation="vertical" style={{ width: '100%' }}>
      <Button size="small" onClick={openFull}>
        {intl.formatMessage({ id: 'pages.reports.preview.openFull' })}
      </Button>
      <iframe
        title={title}
        srcDoc={html}
        sandbox=""
        style={{ width: '100%', height: '80vh', border: 0 }}
      />
    </Space>
  );
}
