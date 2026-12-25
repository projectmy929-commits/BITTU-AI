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
