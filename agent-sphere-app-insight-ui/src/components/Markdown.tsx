import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import styles from './Markdown.module.css';

/** Renders assistant answers as GitHub-flavoured Markdown without raw HTML. */
export function Markdown({ children }: { children: string }) {
  return (
    <div className={styles.insightMarkdown}>
      <ReactMarkdown remarkPlugins={[remarkGfm]}>{children}</ReactMarkdown>
    </div>
  );
}
