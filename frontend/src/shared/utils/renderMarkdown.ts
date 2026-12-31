import { Marked, type MarkedExtension } from 'marked';
import katex from 'katex';
import DOMPurify from 'dompurify';

const escapeHtml = (text: string) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const options: MarkedExtension = {
  gfm: true,
  breaks: true,
  renderer: {
    // Model/user HTML is displayed literally. Images do not trigger remote
    // requests merely by appearing in a generated answer.
    html: ({ text }) => escapeHtml(text),
    image: ({ text }) => escapeHtml(text)
  }
};
const parser = new Marked(options);
// Protect TeX from Markdown emphasis, backslash escapes and line breaks.
const mathParser = new Marked(options, { extensions: [{
  name: 'formula', level: 'inline',
  start: text => text.indexOf('$'),
  tokenizer(text) {
    const match = /^(?:\$\$[\s\S]+?\$\$|\$(?![\s$])(?:\\.|[^$\\\n])+?\$)/.exec(text);
    if (match) return { type: 'formula', raw: match[0] };
  },
  renderer: token => `<code class="chat-formula">${escapeHtml(token.raw)}</code>`
}] });

export function renderMarkdown(source: string, sources: readonly { url: string }[] = [], math = false): string {
  const safeUrls = sources.map(item => {
    try { const url = new URL(item.url); return url.protocol === 'http:' || url.protocol === 'https:' ? url.href : undefined; }
    catch { return undefined; }
  });
  const cited = source.split(/(```[\s\S]*?```|~~~[\s\S]*?~~~)/g).map((part, index) => {
    if (index % 2 === 1) return part;
    return part.replace(/\[W(\d+)\]/g, (marker, number: string) => {
    const url = safeUrls[Number(number) - 1];
    return url ? `[${marker.replace(/&/g, '&amp;').replace(/</g, '&lt;')}](${url})` : marker;
    });
  }).join('');
  const withMath = math && cited.includes('$');
  const html = (withMath ? mathParser : parser).parse(cited, { async: false });
  const clean = DOMPurify.sanitize(html, {
    ALLOWED_TAGS: ['p', 'br', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'strong', 'em', 'del', 'a', 'ul', 'ol', 'li', 'blockquote', 'pre', 'code', 'table', 'thead', 'tbody', 'tr', 'th', 'td', 'hr', 'input'],
    ALLOWED_ATTR: ['href', 'title', 'class', 'start', 'align', 'type', 'checked', 'disabled'],
    ALLOW_DATA_ATTR: false
  });
  const wrapped = clean.replace(/<table>/g, '<div class="markdown-table" role="region" aria-label="消息表格" tabindex="0"><table>').replace(/<\/table>/g, '</table></div>');
  if (!withMath) return wrapped;
  const container = document.createElement('div');
  container.innerHTML = wrapped;
  for (const node of container.querySelectorAll('code.chat-formula')) {
    const raw = node.textContent || '';
    const width = raw.startsWith('$$') ? 2 : 1;
    const formula = document.createElement('span');
    try {
      katex.render(raw.slice(width, -width), formula, {
        displayMode: width === 2, trust: false, strict: 'error', throwOnError: true, maxExpand: 1000, maxSize: 20
      });
      node.replaceWith(formula);
    } catch { node.replaceWith(raw); }
  }
  return container.innerHTML;
}
