import { useIntl } from '@umijs/max';
import { Alert, App, Button, Input, Typography } from 'antd';
import { useEffect, useState } from 'react';
import {
  type ConfigChangeOp,
  parseConfigSentence,
} from '@/components/reportConfig/reportConfigModel';
import type { ReportSectionDef } from '@/constants/reportCatalog';
import styles from './ReportConfig.module.css';

export interface OneSentenceConfigProps {
  sections: ReportSectionDef[] | undefined;
  checked: Record<string, boolean>;
  /** Scope/object/period identity; a change invalidates the pending preview. */
  resetKey: string;
  onApply: (ops: ConfigChangeOp[]) => void;
}

/**
 * Offline one-sentence config panel. 预览变更 runs the built-in rule parser
 * locally (no API); applying the preview is the only way to change the list.
 */
export function OneSentenceConfig({
  sections,
  checked,
  resetKey,
  onApply,
}: OneSentenceConfigProps) {
  const intl = useIntl();
  const { message } = App.useApp();
  const [text, setText] = useState('');
  const [ops, setOps] = useState<ConfigChangeOp[] | null>(null);
  const [unmatched, setUnmatched] = useState(false);
  const t = (name: string, values?: Record<string, string>) =>
    intl.formatMessage({ id: `pages.reports.config.${name}` }, values);

  useEffect(() => {
    setOps(null);
    setUnmatched(false);
  }, [resetKey]);

  const titleOf = (key: string) =>
    sections?.find((section) => section.key === key)?.title ?? key;

  const opLabel = (op: ConfigChangeOp) => {
    if (op.type === 'rename') {
      return t('op.rename', { title: titleOf(op.key), name: op.name });
    }
    return t(`op.${op.type}`, { title: titleOf(op.key) });
  };

  const preview = () => {
    if (!sections?.length) {
      message.warning(t('oneSentence.needScope'));
      return;
    }
    const value = text.trim();
    if (!value) {
      message.warning(t('oneSentence.needText'));
      return;
    }
    const next = parseConfigSentence(value, sections, checked);
    if (!next.length) {
      setOps(null);
      setUnmatched(true);
      return;
    }
    setUnmatched(false);
    setOps(next);
  };

  const apply = () => {
    if (!ops) return;
    onApply(ops);
    setText('');
    setOps(null);
    message.success(t('oneSentence.applied'));
  };

  const cancel = () => {
    setOps(null);
    message.info(t('oneSentence.cancelled'));
  };

  return (
    <div className={styles['insight-config-panel']}>
      <div className={styles['insight-config-label']}>
        {t('oneSentence.label')}
      </div>
      <div className={styles['insight-config-row']}>
        <div className={styles['insight-config-input']}>
          <Input.TextArea
            rows={2}
            value={text}
            placeholder={t('oneSentence.placeholder')}
            onChange={({ target }) => setText(target.value)}
          />
        </div>
        <Button onClick={preview}>{t('oneSentence.preview')}</Button>
      </div>
      <div className={styles['insight-config-hint']}>
        <Typography.Text type="secondary">
          {t('oneSentence.hint')}
        </Typography.Text>
      </div>
      {unmatched ? (
        <div className={styles['insight-config-preview']}>
          <Alert type="warning" showIcon title={t('oneSentence.unmatched')} />
        </div>
      ) : null}
      {ops ? (
        <div className={styles['insight-config-preview']}>
          <Alert
            type="info"
            showIcon
            title={t('oneSentence.previewTitle')}
            description={
              <div>
                <ul className={styles['insight-config-preview-list']}>
                  {ops.map((op) => (
                    <li key={`${op.type}:${op.key}`}>{opLabel(op)}</li>
                  ))}
                </ul>
                <div className={styles['insight-config-preview-ops']}>
                  <Button type="primary" size="small" onClick={apply}>
                    {t('oneSentence.apply')}
                  </Button>
                  <Button size="small" autoInsertSpace={false} onClick={cancel}>
                    {t('oneSentence.cancel')}
                  </Button>
                </div>
              </div>
            }
          />
        </div>
      ) : null}
    </div>
  );
}
