/**
 * BhashaX text helpers.
 * Keeps PDF text item geometry instead of inserting a space between every item.
 */

function cleanPdfText(value) {
  return String(value ?? "")
    .replace(/\u00a0/g, " ")
    .replace(/[ \t]+\n/g, "\n")
    .replace(/\n[ \t]+/g, "\n")
    .replace(/[ \t]{2,}/g, " ")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
}

export function extractPdfText(items = []) {
  let output = "";
  let previous = null;

  for (const item of items) {
    const value = String(item?.str ?? "");
    if (!value) {
      if (item?.hasEOL && output && !output.endsWith("\n")) output += "\n";
      if (item?.hasEOL) previous = null;
      continue;
    }

    const transform = Array.isArray(item.transform) ? item.transform : [];
    const x = Number(transform[4]);
    const y = Number(transform[5]);
    const fontSize = Math.max(
      4,
      Math.hypot(Number(transform[0]) || 0, Number(transform[1]) || 0) ||
        Number(item.height) || 10
    );
    const width = Number(item.width);
    const hasGeometry =
      Number.isFinite(x) && Number.isFinite(y) &&
      Number.isFinite(width) && width >= 0;

    if (previous && hasGeometry && previous.hasGeometry) {
      const verticalDelta = Math.abs(y - previous.y);
      const lineTolerance = Math.max(
        2,
        Math.min(fontSize, previous.fontSize) * 0.42
      );

      if (verticalDelta > lineTolerance) {
        if (!output.endsWith("\n")) output += "\n";
      } else {
        const gap = x - previous.endX;
        const spaceThreshold = Math.max(
          1.25,
          Math.min(fontSize, previous.fontSize) * 0.2
        );
        const previousHasSpace = /[ \t\n]$/.test(output);
        const nextIsPunctuation = /^[,.;:!?%)\]}]/u.test(value);
        if (gap > spaceThreshold && !previousHasSpace && !nextIsPunctuation) {
          output += " ";
        }
      }
    } else if (previous && !hasGeometry && !previous.hasGeometry) {
      // Geometry is absent in some PDF producers. Preserve word separation
      // rather than joining unrelated text items into one long word.
      if (!/[ \t\n]$/.test(output) && !/^[,.;:!?%)\]}]/u.test(value)) {
        output += " ";
      }
    }

    output += value;
    previous = hasGeometry
      ? { endX: x + width, y, fontSize, hasGeometry: true }
      : { endX: 0, y: 0, fontSize, hasGeometry: false };

    if (item?.hasEOL) {
      if (!output.endsWith("\n")) output += "\n";
      previous = null;
    }
  }

  return cleanPdfText(output);
}

export function splitUtf8(text, maxBytes = 420) {
  const input = String(text ?? "");
  if (!input) return [];
  if (!Number.isInteger(maxBytes) || maxBytes < 8) {
    throw new RangeError("maxBytes must be an integer of at least 8.");
  }

  const encoder = new TextEncoder();
  const tokens = input.match(/\S+\s*/gu) || [input];
  const chunks = [];
  let current = "";

  const pushCurrent = () => {
    if (current) chunks.push(current);
    current = "";
  };

  for (const token of tokens) {
    if (encoder.encode(token).length <= maxBytes) {
      if (encoder.encode(current + token).length <= maxBytes) {
        current += token;
      } else {
        pushCurrent();
        current = token;
      }
      continue;
    }

    pushCurrent();
    let piece = "";
    for (const character of Array.from(token)) {
      if (encoder.encode(piece + character).length > maxBytes) {
        if (piece) chunks.push(piece);
        piece = "";
      }
      piece += character;
    }
    current = piece;
  }

  pushCurrent();
  return chunks;
}

export function utf8Length(text) {
  return new TextEncoder().encode(String(text ?? "")).length;
}


/** Validate a selected page range for memory-bounded PDF processing. */
export function resolvePageRange(startPage, endPage, totalPages, maxBatchPages = 20) {
  const start = Number(startPage);
  const end = Number(endPage);
  const total = Number(totalPages);
  const maxBatch = Number(maxBatchPages);
  if (![start, end, total, maxBatch].every(Number.isSafeInteger)) {
    throw new RangeError("पेज नंबर और batch सीमा पूर्णांक होनी चाहिए।");
  }
  if (total < 1) throw new RangeError("PDF में कोई valid page नहीं है।");
  if (start < 1 || end < 1 || start > end) {
    throw new RangeError("पहला और आखिरी पेज सही क्रम में चुनें।");
  }
  if (end > total) {
    throw new RangeError("इस PDF में कुल " + total + " पेज हैं; आखिरी पेज इससे अधिक नहीं हो सकता।");
  }
  if (maxBatch < 1 || end - start + 1 > maxBatch) {
    throw new RangeError("एक batch में अधिकतम " + maxBatch + " पेज चुनें।");
  }
  return { startPage: start, endPage: end, pageCount: end - start + 1 };
}

export function formatPdfError(error) {
  const name = String(error?.name || "");
  if (name === "PasswordException") {
    return "यह PDF password-protected है या password गलत है। Password हटाकर/सही password से खुलने वाली PDF चुनें।";
  }
  if (name === "InvalidPDFException") {
    return "PDF damaged या malformed है। फ़ाइल को दोबारा export/download करके चुनें।";
  }
  if (name === "MissingPDFException") {
    return "PDF file नहीं मिली। फ़ाइल फिर से चुनें।";
  }
  if (name === "UnexpectedResponseException") {
    return "PDF data पढ़ने में समस्या हुई। फ़ाइल पूरी download हुई है या नहीं जाँचें।";
  }
  if (error instanceof RangeError) return error.message;
  return String(error?.message || "अज्ञात PDF त्रुटि।");
}
