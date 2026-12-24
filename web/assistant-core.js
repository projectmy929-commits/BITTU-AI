export const ASSISTANT_STORAGE_KEY = "bittu_voice_assistant_v1";

const WEEKDAYS = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"];

export function getTimeZone() {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || "Asia/Kolkata";
  } catch {
    return "Asia/Kolkata";
  }
}

export function getZonedParts(date = new Date(), timeZone = getTimeZone()) {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hourCycle: "h23"
  }).formatToParts(date);
  const result = {};
  for (const part of parts) {
    if (part.type !== "literal") result[part.type] = Number(part.value);
  }
  if (result.hour === 24) result.hour = 0;
  return result;
}

function dateKey(parts) {
  return [
    String(parts.year).padStart(4, "0"),
    String(parts.month).padStart(2, "0"),
    String(parts.day).padStart(2, "0")
  ].join("-");
}

function addCalendarDays(parts, days) {
  const date = new Date(Date.UTC(parts.year, parts.month - 1, parts.day + days));
  return {
    year: date.getUTCFullYear(),
    month: date.getUTCMonth() + 1,
    day: date.getUTCDate()
  };
}

export function makeZonedDateTime(year, month, day, hour, minute, timeZone = getTimeZone()) {
  const desired = Date.UTC(year, month - 1, day, hour, minute, 0);
  let guess = desired;
  for (let i = 0; i < 5; i += 1) {
    const current = getZonedParts(new Date(guess), timeZone);
    const represented = Date.UTC(
      current.year, current.month - 1, current.day,
      current.hour, current.minute, current.second
    );
    const delta = desired - represented;
    if (delta === 0) break;
    guess += delta;
  }
  return new Date(guess).toISOString();
}

function resolveDatePhrase(text, now, timeZone) {
  const localNow = getZonedParts(now, timeZone);
  const lower = text.toLowerCase();
  if (/\btomorrow\b/.test(lower)) return addCalendarDays(localNow, 1);
  if (/\btoday\b/.test(lower)) {
    return { year: localNow.year, month: localNow.month, day: localNow.day };
  }

  const weekdayMatch = lower.match(/\b(?:next\s+|on\s+)(sunday|monday|tuesday|wednesday|thursday|friday|saturday)\b/);
  if (!weekdayMatch) return null;
  const target = WEEKDAYS.indexOf(weekdayMatch[1]);
  const current = new Date(Date.UTC(localNow.year, localNow.month - 1, localNow.day)).getUTCDay();
  let delta = (target - current + 7) % 7;
  if (delta === 0 || /\bnext\s+/.test(weekdayMatch[0])) delta = delta === 0 ? 7 : delta;
  return addCalendarDays(localNow, delta);
}

function resolveClock(text) {
  const match = text.match(/\b(\d{1,2})(?::([0-5]\d))?\s*(am|pm|in the morning|in the afternoon|in the evening|morning|afternoon|evening)\b/i);
  if (!match) return null;
  let hour = Number(match[1]);
  const minute = Number(match[2] || 0);
  const marker = match[3].toLowerCase();
  const pm = marker === "pm" || marker.includes("afternoon") || marker.includes("evening");
  const am = marker === "am" || marker.includes("morning");
  if (hour < 1 || hour > 12) return null;
  if (pm && hour !== 12) hour += 12;
  if (am && hour === 12) hour = 0;
  return { hour, minute };
}

function formatWhen(iso, timeZone) {
  return new Intl.DateTimeFormat("en-IN", {
    timeZone,
    weekday: "short",
    day: "numeric",
    month: "short",
    year: "numeric",
    hour: "numeric",
    minute: "2-digit",
    hour12: true
  }).format(new Date(iso));
}

function contactMatches(query, contacts) {
  const normalized = String(query || "").trim().toLowerCase();
  if (!normalized) return [];
  return (contacts || []).filter((contact) => {
    const name = String(contact.name || "").toLowerCase();
    const email = String(contact.email || "").toLowerCase();
    return name === normalized || name.startsWith(normalized + " ") ||
      normalized === name.split(/\s+/)[0] || email === normalized;
  });
}

function createCalendarIntent(text, context) {
  const meetingMatch = text.match(/\b(?:schedule|book|create|arrange|set up)\b[\s\S]*?\bmeeting\s+with\s+(.+?)(?=\s+(?:next\s+)?(?:sunday|monday|tuesday|wednesday|thursday|friday|saturday)\b|\s+at\b|$)/i);
  if (!meetingMatch) return null;

  const date = resolveDatePhrase(text, context.now, context.timeZone);
  const clock = resolveClock(text);
  if (!date) {
    return { type: "followup", question: "Which date should I use for the meeting?", followupType: "missing-date", originalText: text };
  }
  if (!clock) {
    return { type: "followup", question: "What time should I schedule the meeting?", followupType: "missing-time", originalText: text };
  }

  const durationMatch = text.match(/\b(\d{1,3})\s*[- ]?minute\b/i);
  const durationMinutes = Math.max(5, Math.min(480, Number(durationMatch?.[1] || 30)));
  const nameQuery = meetingMatch[1].trim().replace(/[.,!?]+$/, "");
  const candidates = contactMatches(nameQuery, context.contacts || []);
  if (candidates.length !== 1) {
    return {
      type: "followup",
      question: candidates.length > 1
        ? "I found more than one " + nameQuery + ". Which contact should I use?"
        : "I couldn't match " + nameQuery + " to a saved contact. Which exact attendee should I use?",
      followupType: "contact",
      candidates,
      intent: {
        kind: "calendar.create",
        title: "Meeting with " + nameQuery,
        date: dateKey(date),
        hour: clock.hour,
        minute: clock.minute,
        durationMinutes,
        timeZone: context.timeZone,
        contactQuery: nameQuery
      }
    };
  }

  return {
    type: "calendar.propose",
    intent: {
      kind: "calendar.create",
      title: "Meeting with " + candidates[0].name,
      date: dateKey(date),
      hour: clock.hour,
      minute: clock.minute,
      startAt: makeZonedDateTime(date.year, date.month, date.day, clock.hour, clock.minute, context.timeZone),
      durationMinutes,
      timeZone: context.timeZone,
      attendee: candidates[0]
    }
  };
}

export function parseAssistantIntent(input, options = {}) {
  const text = String(input || "").trim();
  const lower = text.toLowerCase();
  const context = {
    now: options.now instanceof Date ? options.now : new Date(),
    timeZone: options.timeZone || getTimeZone(),
    contacts: options.contacts || [],
    pendingAction: options.pendingAction || null
  };
  if (!text) return { type: "empty" };

  if (/\b(?:stop speaking|be quiet|stop talking)\b/i.test(text)) return { type: "control", action: "stop-speaking" };
  if (/\b(?:read that back|read it back|repeat that)\b/i.test(text)) return { type: "control", action: "read-back" };
  if (/\b(?:cancel that|cancel it|never mind|nevermind)\b/i.test(text)) return { type: "control", action: "cancel" };
  if (/^(?:confirm|approve|yes|do it|go ahead)\.?$/i.test(text)) return { type: "control", action: "confirm" };

  const changeMatch = text.match(/\bchange that to\s+(\d{1,2}(?::[0-5]\d)?\s*(?:am|pm|in the morning|in the afternoon|in the evening|morning|afternoon|evening))\b/i);
  if (changeMatch) {
    if (!context.pendingAction || context.pendingAction.kind !== "calendar.create") {
      return { type: "followup", question: "Which pending meeting should I change?", followupType: "missing-pending-action" };
    }
    const clock = resolveClock(changeMatch[1]);
    if (!clock) return { type: "followup", question: "What exact time should I use?", followupType: "missing-time" };
    const dateParts = context.pendingAction.date.split("-").map(Number);
    return {
      type: "calendar.adjust-time",
      hour: clock.hour,
      minute: clock.minute,
      startAt: makeZonedDateTime(dateParts[0], dateParts[1], dateParts[2], clock.hour, clock.minute, context.pendingAction.timeZone || context.timeZone)
    };
  }

  if (/\b(?:what(?:'s| is) on|show me|check)\b[\s\S]*\bcalendar\b|\bcalendar\b[\s\S]*\b(?:today|this afternoon|tomorrow|agenda|events)\b/i.test(text)) {
    return { type: "calendar.query", range: /\bafternoon\b/i.test(text) ? "afternoon" : "today" };
  }

  const emailMatch = text.match(/\bdraft(?:\s+an?)?\s+email\s+to\s+(.+?)\s+(?:saying|that)\s+([\s\S]+)/i);
  if (emailMatch) {
    const recipientQuery = emailMatch[1].trim().replace(/[.,!?]+$/, "");
    const candidates = contactMatches(recipientQuery, context.contacts);
    if (candidates.length !== 1) {
      return {
        type: "followup",
        question: candidates.length > 1
          ? "I found more than one " + recipientQuery + ". Which recipient should I use?"
          : "I couldn't match " + recipientQuery + " to a saved contact. Which exact recipient should I use?",
        followupType: "contact",
        candidates,
        intent: {
          kind: "email.draft",
          recipientQuery,
          body: emailMatch[2].trim()
        }
      };
    }
    return {
      type: "email.draft",
      recipient: candidates[0],
      body: emailMatch[2].trim(),
      subject: "Message from BITTU"
    };
  }

  // Draft bodies are untrusted content; identify the draft before scanning its body for action phrases.
  const calendarIntent = createCalendarIntent(text, context);
  if (calendarIntent) return calendarIntent;

  const shoppingMatch = text.match(/\b(?:add|put|include)\s+(.+?)\s+(?:to|in|on)\s+(?:my\s+)?(?:shopping|grocery)\s+list\b/i);
  if (shoppingMatch) {
    const items = shoppingMatch[1].split(/,| and /i).map((item) => item.trim().replace(/[.!?]+$/, "")).filter(Boolean);
    if (items.length) return { type: "shopping.add", items };
  }

  if (/\b(?:remind me|set a reminder)\b/i.test(text)) {
    const titleMatch = text.match(/\bto\s+(.+)$/i);
    const date = resolveDatePhrase(text, context.now, context.timeZone);
    const clock = resolveClock(text);
    if (!titleMatch) return { type: "followup", question: "What should I remind you about?", followupType: "reminder-title" };
    if (!date) return { type: "followup", question: "What date should I set the reminder for?", followupType: "reminder-date", originalText: text };
    if (!clock) return { type: "followup", question: "What time should I set the reminder for?", followupType: "reminder-time", originalText: text };
    const dueAt = makeZonedDateTime(date.year, date.month, date.day, clock.hour, clock.minute, context.timeZone);
    return {
      type: "reminder.create",
      title: titleMatch[1].trim().replace(/[.!?]+$/, ""),
      dueAt,
      date: dateKey(date),
      timeZone: context.timeZone,
      displayTime: formatWhen(dueAt, context.timeZone)
    };
  }

  const noteMatch = text.match(/^(?:make a note(?: that)?|note that|save a note(?: that)?)\s+([\s\S]+)/i);
  if (noteMatch) {
    return { type: "note.create", text: noteMatch[1].trim().replace(/[.!?]+$/, "") };
  }

  if (lower === "help" || /\bwhat can you do\b/i.test(text)) return { type: "help" };
  return { type: "question", text };
}

export function resolveContactFollowup(followup, contact) {
  if (!followup || followup.type !== "followup" || followup.followupType !== "contact" || !contact) {
    return { type: "error", message: "That contact choice is no longer available." };
  }
  if (followup.intent?.kind === "calendar.create") {
    const intent = followup.intent;
    const [year, month, day] = intent.date.split("-").map(Number);
    return {
      type: "calendar.propose",
      intent: {
        kind: "calendar.create",
        title: "Meeting with " + contact.name,
        date: intent.date,
        hour: intent.hour,
        minute: intent.minute,
        startAt: makeZonedDateTime(year, month, day, intent.hour, intent.minute, intent.timeZone),
        durationMinutes: intent.durationMinutes,
        timeZone: intent.timeZone,
        attendee: contact
      }
    };
  }
  if (followup.intent?.kind === "email.draft") {
    return {
      type: "email.draft",
      recipient: contact,
      body: followup.intent.body,
      subject: "Message from BITTU"
    };
  }
  return { type: "error", message: "The request could not be completed." };
}

export function formatDateTime(iso, timeZone = getTimeZone()) {
  return formatWhen(iso, timeZone);
}


export function isDuplicateCalendarEvent(events, candidate) {
  const attendeeName = String(candidate.attendee?.name || candidate.attendee || "").trim().toLowerCase();
  return (events || []).some((event) =>
    String(event.title || "").trim().toLowerCase() === String(candidate.title || "").trim().toLowerCase() &&
    event.startAt === candidate.startAt &&
    Number(event.durationMinutes) === Number(candidate.durationMinutes) &&
    String(event.attendee?.name || event.attendee || "").trim().toLowerCase() === attendeeName
  );
}
