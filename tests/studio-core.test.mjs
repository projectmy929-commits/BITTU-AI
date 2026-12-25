import test from "node:test";
import assert from "node:assert/strict";
import { extractGeneratedHtml, sanitizeWebsiteHtml } from "../web/studio-core.mjs";

test("wraps a useful HTML fragment in a complete document", () => {
  const html = sanitizeWebsiteHtml("<main><h1>Hello</h1></main>");
  assert.match(html, /<html lang="en">/);
  assert.match(html, /<h1>Hello<\/h1>/);
  assert.match(html, /Content-Security-Policy/);
});

test("removes scripts, event handlers, forms and embedded documents", () => {
  const html = sanitizeWebsiteHtml(
    '<!doctype html><html><head></head><body><button onclick="alert(1)">Go</button><script>alert(2)</script><form><input></form><iframe src="https://example.com"></iframe></body></html>'
  );
  assert.doesNotMatch(html, /<script|onclick|<form|<iframe|alert\(/i);
  assert.match(html, /<button>Go<\/button>/);
});

test("blocks remote assets and javascript URLs", () => {
  const html = sanitizeWebsiteHtml(
    '<html><head></head><body><img src="https://example.com/a.png"><a href="javascript:alert(1)">x</a><style>.x{background:url(https://example.com/x.png)}</style></body></html>'
  );
  assert.doesNotMatch(html, /src="https?:|href="javascript:|url\(https?:/i);
  assert.match(html, /default-src 'none'/);
});

test("extracts a fenced HTML document and sanitizes it", () => {
  const html = extractGeneratedHtml('Here is your page:\n\x60\x60\x60html\n<html><head></head><body><h1>Ready</h1><script>run()</script></body></html>\n\x60\x60\x60');
  assert.match(html, /<h1>Ready<\/h1>/);
  assert.doesNotMatch(html, /<script/i);
});

test("rejects empty and oversized generated content", () => {
  assert.throws(() => sanitizeWebsiteHtml("  "), /empty/);
  assert.throws(() => sanitizeWebsiteHtml("x".repeat(200001)), /200 KB/);
});
