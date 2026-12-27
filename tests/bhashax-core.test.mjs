import test from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { extractPdfText, splitUtf8, utf8Length, resolvePageRange, formatPdfError } from "../web/bhashax/bhashax-core.mjs";

function item(str, x, y, width, hasEOL = false) {
  return {
    str,
    width,
    height: 10,
    transform: [10, 0, 0, 10, x, y],
    hasEOL,
  };
}

test("PDF text extraction inserts a space only for a real word-sized gap", () => {
  const text = extractPdfText([
    item("Hindi", 10, 100, 25),
    item("translation", 39, 100, 52),
    item("works.", 95, 100, 30, true),
  ]);
  assert.equal(text, "Hindi translation works.");
});

test("PDF text extraction does not add spaces between tightly positioned text items", () => {
  const text = extractPdfText([
    item("Deva", 10, 100, 20),
    item("nagari", 30.5, 100, 28, true),
  ]);
  assert.equal(text, "Devanagari");
});

test("PDF text extraction retains line breaks from PDF.js hasEOL and geometry", () => {
  const text = extractPdfText([
    item("First line", 10, 100, 55, true),
    item("Second line", 10, 84, 62),
    item("Third line", 10, 68, 50, true),
  ]);
  assert.equal(text, "First line\nSecond line\nThird line");
});

test("PDF text extraction handles items with no geometry without concatenating words", () => {
  const text = extractPdfText([{ str: "Hello" }, { str: "world" }]);
  assert.equal(text, "Hello world");
});

test("UTF-8 chunking never exceeds the byte limit and preserves the full input", () => {
  const source = "This is a long document. हिंदी भाषा के अक्षर सही रहने चाहिए। ".repeat(12);
  const chunks = splitUtf8(source, 48);
  assert.ok(chunks.length > 1);
  assert.equal(chunks.join(""), source);
  assert.ok(chunks.every(chunk => utf8Length(chunk) <= 48));
});

test("UTF-8 chunking does not split surrogate pairs or empty text", () => {
  const source = "A😀B😀C😀D😀";
  const chunks = splitUtf8(source, 8);
  assert.equal(chunks.join(""), source);
  assert.ok(chunks.every(chunk => utf8Length(chunk) <= 8));
  assert.deepEqual(splitUtf8(""), []);
});

test("UTF-8 chunking rejects unsafe limits", () => {
  assert.throws(() => splitUtf8("hello", 4), RangeError);
});


test("the browser module embedded in index.html is valid JavaScript", () => {
  const html = readFileSync(new URL("../web/bhashax/index.html", import.meta.url), "utf8");
  const match = html.match(/<script type="module">([\s\S]*?)<\/script>/u);
  assert.ok(match, "index.html must contain one module script");

  const directory = mkdtempSync(join(tmpdir(), "bhashax-module-check-"));
  const filePath = join(directory, "app.mjs");
  try {
    writeFileSync(filePath, match[1], "utf8");
    const result = spawnSync(process.execPath, ["--check", filePath], {
      encoding: "utf8"
    });
    assert.equal(result.status, 0, result.stderr || result.stdout);
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});


test("PDF page ranges support documents over 100 pages in small batches", () => {
  assert.deepEqual(resolvePageRange(101, 120, 350, 20), {
    startPage: 101,
    endPage: 120,
    pageCount: 20
  });
});

test("PDF page range enforces only the selected batch limit", () => {
  assert.throws(() => resolvePageRange(1, 21, 350, 20), /अधिकतम 20 पेज/u);
});

test("PDF page range reports actual total when requested range is out of bounds", () => {
  assert.throws(() => resolvePageRange(101, 120, 115, 20), /कुल 115 पेज/u);
});

test("PDF page range rejects zero, reversed and non-integer values", () => {
  assert.throws(() => resolvePageRange(0, 10, 300, 20), RangeError);
  assert.throws(() => resolvePageRange(10, 9, 300, 20), RangeError);
  assert.throws(() => resolvePageRange(1.5, 10, 300, 20), RangeError);
});

test("PDF errors distinguish password and malformed documents", () => {
  assert.match(formatPdfError({ name: "PasswordException" }), /password-protected/u);
  assert.match(formatPdfError({ name: "InvalidPDFException" }), /damaged या malformed/u);
});


test("BhashaX browser entry has large-PDF batch controls and bilingual OCR", () => {
  const html = readFileSync(new URL("../web/bhashax/index.html", import.meta.url), "utf8");
  assert.match(html, /MAX_BATCH_PAGES = 20/u);
  assert.ok(html.includes("createWorker([\"eng\", \"hin\"], 1"), "bilingual OCR must be configured");
  assert.match(html, /id="startPage"/u);
  assert.match(html, /id="endPage"/u);
  assert.match(html, /id="checkServices"/u);
  assert.doesNotMatch(html, /MAX_PAGES = 100/u);
  assert.ok(html.includes("Browser का network flag online है। इससे OCR/CDN या translation API की availability साबित नहीं होती"));
});


test("BhashaX exports partial translated batches and labels failed pages", () => {
  const html = readFileSync(new URL("../web/bhashax/index.html", import.meta.url), "utf8");
  assert.match(html, /function hasAnyTranslation\(\)/u);
  assert.ok(html.includes('if (!hasAnyTranslation() || busy) return;'));
  assert.ok(html.includes('[अनुवाद उपलब्ध नहीं: '));
  assert.ok(html.includes('if (!sourceFile || !hasAnyTranslation() || busy) return;'));
});
