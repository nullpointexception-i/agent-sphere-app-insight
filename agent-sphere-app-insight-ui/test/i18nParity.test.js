const fs = require('node:fs');
const path = require('node:path');

function localeKeys(fileName) {
  const file = path.join(__dirname, '..', 'src', 'locales', fileName);
  const text = fs.readFileSync(file, 'utf8');
  return [...text.matchAll(/'([^']+)':/g)].map((match) => match[1]).sort();
}

describe('locale parity', () => {
  it('keeps zh-CN and en-US keys aligned', () => {
    expect(localeKeys('en-US.ts')).toEqual(localeKeys('zh-CN.ts'));
  });
});
