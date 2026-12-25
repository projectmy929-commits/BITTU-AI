const MAX_HTML_LENGTH = 200000;

export function sanitizeWebsiteHtml(source) {
  if (typeof source !== "string" || !source.trim()) {
    throw new TypeError("Generated HTML is empty.");
  }
  if (source.length > MAX_HTML_LENGTH) {
    throw new RangeError("Generated HTML is larger than 200 KB.");
  }

  let html = source
    .replace(/^\uFEFF/u, "")
    .trim()
    .replace(/^\x60{3}(?:html)?\s*/iu, "")
    .replace(/\s*\x60{3}$/u, "")
    .trim();

  // The preview is intentionally static: no executable scripts, forms or embeds.
  html = html
    .replace(/<script\b[^>]*>[\s\S]*?<\/script\s*>/giu, "")
    .replace(/<(?:iframe|object|embed|applet|portal|base)\b[^>]*>[\s\S]*?<\/(?:iframe|object|embed|applet|portal)\s*>/giu, "")
    .replace(/<(?:iframe|object|embed|applet|portal|base)\b[^>]*\/?>/giu, "")
    .replace(/<form\b[^>]*>[\s\S]*?<\/form\s*>/giu, "")
    .replace(/<form\b[^>]*\/?>/giu, "")
    .replace(/<meta\b[^>]*http-equiv\s*=\s*(["']?)refresh\1[^>]*>/giu, "")
    .replace(/<meta\b[^>]*http-equiv\s*=\s*(["']?)content-security-policy\1[^>]*>/giu, "")
    .replace(/<link\b[^>]*>/giu, "")
    .replace(/\s+on[a-z]+\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)/giu, "")
    .replace(/\s+(?:src|srcset|poster)\s*=\s*(["'])\s*(?:https?:|\/\/|javascript:)[\s\S]*?\1/giu, "")
    .replace(/\s+href\s*=\s*(["'])\s*javascript:[\s\S]*?\1/giu, "")
    .replace(/url\(\s*(["']?)\s*(?:https?:|\/\/)[^)]*\)/giu, "none")
    .replace(/@import\s+[^;]+;?/giu, "");

  const policy = '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; img-src data: blob:; style-src \'unsafe-inline\'; font-src data:; base-uri \'none\'; form-action \'none\'">';

  if (!/<html\b/iu.test(html)) {
    html = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">${policy}<title>BITTU generated website</title></head><body>${html}</body></html>`;
  } else if (/<head\b[^>]*>/iu.test(html)) {
    html = html.replace(/<head\b[^>]*>/iu, (head) => head + policy);
  } else {
    html = html.replace(/<html\b[^>]*>/iu, (root) => root + "<head>" + policy + "</head>");
  }

  return html;
}

export function extractGeneratedHtml(answer) {
  if (typeof answer !== "string") throw new TypeError("AI response must be text.");
  const trimmed = answer.trim();
  const fenced = trimmed.match(/\x60{3}(?:html)?\s*([\s\S]*?)\s*\x60{3}/iu);
  const candidate = fenced ? fenced[1] : trimmed;
  const start = candidate.search(/<!doctype\s+html|<html\b|<body\b/iu);
  const markup = start >= 0 ? candidate.slice(start) : candidate;
  return sanitizeWebsiteHtml(markup);
}
