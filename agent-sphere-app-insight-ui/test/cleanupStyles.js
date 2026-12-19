// Testing Library unmounts the page and its portals, but styles injected into
// the head otherwise accumulate and slow down every subsequent role query.
if (typeof document !== 'undefined') {
  let existingStyles;
  beforeEach(() => {
    existingStyles = new Set(document.head.querySelectorAll('style'));
  });
  afterEach(() => {
    for (const style of document.head.querySelectorAll('style[data-css-hash]')) {
      if (!existingStyles.has(style)) style.remove();
    }
  });
}
