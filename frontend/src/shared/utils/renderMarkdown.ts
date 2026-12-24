import { Marked } from 'marked';
import DOMPurify from 'dompurify';

const escapeHtml = (text: string) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const parser = new Marked({
  gfm: true,
  breaks: true,
  renderer: {
    // Model/user HTML is displayed literally. Images do not trigger remote
    // requests merely by appearing in a generated answer.
    html: ({ text }) => escapeHtml(text),
    image: ({ text }) => escapeHtml(text)
  }
});

export function renderMarkdown(source: string): string {
  const html = parser.parse(source, { async: false });
  const clean = DOMPurify.sanitize(html, {
    ALLOWED_TAGS: ['p', 'br', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'strong', 'em', 'del', 'a', 'ul', 'ol', 'li', 'blockquote', 'pre', 'code', 'table', 'thead', 'tbody', 'tr', 'th', 'td', 'hr', 'input'],
    ALLOWED_ATTR: ['href', 'title', 'class', 'start', 'align', 'type', 'checked', 'disabled'],
    ALLOW_DATA_ATTR: false
  });
  return clean.replace(/<table>/g, '<div class="markdown-table" role="region" aria-label="消息表格" tabindex="0"><table>').replace(/<\/table>/g, '</table></div>');
}
