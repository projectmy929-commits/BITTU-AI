import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import {
  ASSISTANT_STORAGE_KEY,
  getTimeZone,
  getZonedParts,
  makeZonedDateTime,
  parseAssistantIntent,
  resolveContactFollowup,
  formatDateTime,
  isDuplicateCalendarEvent
} from "./assistant-core.js";

const SUPABASE_URL = "https://pwxnrkaqgqpktyflmvxq.supabase.co";
const SUPABASE_PUBLISHABLE_KEY = "sb_publishable_s0cWWKgXsXUBzcNKjLnxoA_9Z__-qlN";
const API_BASE = window.BITTU_CONFIG?.apiBase || "https://bittu-ai.onrender.com";
const supabase = createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY, {
  auth: { persistSession: true, autoRefreshToken: true, detectSessionInUrl: true }
});
const $ = (id) => document.getElementById(id);
const MODE_KEY = "bittu_flow_mode_v1";
const SESSION_KEY = "bittu_flow_session_v1";
const PROVIDER_LABELS = {
  custom: "BITTU custom model",
  openrouter: "OpenRouter",
  openai: "OpenAI",
  gemini: "Gemini",
  claude: "Claude",
  deepseek: "DeepSeek",
  groq: "Groq",
  grok: "Grok"
};

const sampleContacts = [
  { id: "demo-priya-sharma", name: "Priya Sharma", email: "priya.sharma@example.test", note: "Work contact" },
  { id: "demo-priya-singh", name: "Priya Singh", email: "priya.singh@example.test", note: "Personal contact" },
  { id: "demo-arjun", name: "Arjun Mehta", email: "arjun.mehta@example.test", note: "Work contact" }
];

function assistantSessionId() {
  let id = localStorage.getItem(SESSION_KEY);
  if (!id) {
    id = "bittu-v2-voice-" + crypto.randomUUID();
    localStorage.setItem(SESSION_KEY, id);
  }
  return id;
}

function blankState() {
  return { shopping: [], notes: [], reminders: [], events: [], drafts: [], completedKeys: [] };
}
function loadState() {
  try {
    const parsed = JSON.parse(localStorage.getItem(ASSISTANT_STORAGE_KEY) || "null");
    return parsed && typeof parsed === "object" ? { ...blankState(), ...parsed } : blankState();
  } catch {
    return blankState();
  }
}
let data = loadState();
let isDemo = localStorage.getItem(MODE_KEY) !== "personal";
let timeZone = localStorage.getItem("bittu_flow_timezone_v1") || getTimeZone();
let pendingAction = null;
let pendingFollowup = null;
let lastAnswer = "";
let undoHandler = null;
let recognition = null;
let isListening = false;
let providerChoices = [];
let reminderTimer = null;

function persist() {
  try {
    localStorage.setItem(ASSISTANT_STORAGE_KEY, JSON.stringify(data));
  } catch {
    showToast("This browser could not save local data. Check available storage.");
  }
}
function setVoiceState(state, label) {
  $("voiceState").dataset.state = state;
  $("voiceStateText").textContent = label;
}
function addMessage(text, role = "assistant") {
  const row = document.createElement("div");
  row.className = "message-row " + (role === "user" ? "user-row" : role === "system" ? "" : "assistant-row");
  const avatar = document.createElement("div");
  avatar.className = "message-avatar";
  avatar.textContent = role === "user" ? "Y" : "B";
  const bubble = document.createElement("div");
  bubble.className = "message-bubble " + (role === "user" ? "user-bubble" : role === "system" ? "system-bubble" : "assistant-bubble");
  const paragraph = document.createElement("p");
  paragraph.textContent = text;
  bubble.appendChild(paragraph);
  if (role !== "system") {
    const meta = document.createElement("span");
    meta.className = "message-meta";
    meta.textContent = role === "user" ? "YOU" : "BITTU · " + new Date().toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
    bubble.appendChild(meta);
  }
  if (role === "system") row.appendChild(bubble);
  else { row.appendChild(avatar); row.appendChild(bubble); }
  $("messages").appendChild(row);
  $("messages").scrollTop = $("messages").scrollHeight;
  return bubble;
}
function showToast(message, undo = null) {
  $("toastText").textContent = message;
  undoHandler = typeof undo === "function" ? undo : null;
  $("undoButton").hidden = !undoHandler;
  $("toast").hidden = false;
  window.clearTimeout(showToast.timer);
  showToast.timer = window.setTimeout(() => { $("toast").hidden = true; undoHandler = null; }, 6500);
}
function speak(text) {
  if (!("speechSynthesis" in window) || !text) return;
  window.speechSynthesis.cancel();
  const utterance = new SpeechSynthesisUtterance(String(text).slice(0, 260));
  utterance.lang = $("languageSelect").value || "en-US";
  utterance.rate = 1.02;
  utterance.pitch = 1;
  utterance.onstart = () => setVoiceState("speaking", "Speaking");
  utterance.onend = () => setVoiceState(isListening ? "listening" : "idle", isListening ? "Listening" : "Idle");
  utterance.onerror = () => setVoiceState("idle", "Idle");
  window.speechSynthesis.speak(utterance);
}
function stopSpeaking() {
  if ("speechSynthesis" in window) window.speechSynthesis.cancel();
  if (!isListening) setVoiceState("idle", "Idle");
}
function reply(text, spokenText = text) {
  lastAnswer = spokenText || text;
  addMessage(text, "assistant");
  speak(lastAnswer);
}
function getDemoEvents() {
  const today = getZonedParts(new Date(), timeZone);
  const make = (id, title, hour, minute, durationMinutes, attendee) => {
    const startAt = makeZonedDateTime(today.year, today.month, today.day, hour, minute, timeZone);
    return { id, title, startAt, durationMinutes, calendar: "Demo calendar", attendee: attendee || "You", demo: true };
  };
  return [
    make("sample-project-review", "Project review", 15, 30, 30, "You"),
    make("sample-design-sync", "Design catch-up", 17, 0, 45, "You")
  ];
}
function allEvents() {
  return [...(isDemo ? getDemoEvents() : []), ...data.events];
}
function formatTimeOnly(iso) {
  return new Intl.DateTimeFormat("en-IN", { timeZone, hour: "numeric", minute: "2-digit" }).format(new Date(iso));
}
function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}
function empty(container, message) {
  container.replaceChildren(el("div", "empty-state", message));
}
function makeDeleteButton(label, onClick) {
  const button = el("button", "list-remove", "×");
  button.type = "button";
  button.title = label;
  button.setAttribute("aria-label", label);
  button.addEventListener("click", onClick);
  return button;
}
function renderLists() {
  $("shoppingCount").textContent = String(data.shopping.length);
  if (!data.shopping.length) empty($("shoppingList"), "Your list is ready.");
  else {
    $("shoppingList").replaceChildren();
    for (const item of data.shopping) {
      const row = el("div", "list-item");
      const main = el("div", "list-item-main");
      main.appendChild(el("strong", "", item.text));
      main.appendChild(el("small", "", "Saved on this device"));
      row.append(main, makeDeleteButton("Remove " + item.text, () => {
        data.shopping = data.shopping.filter((entry) => entry.id !== item.id);
        persist(); renderLists(); showToast("Removed " + item.text + ".");
      }));
      $("shoppingList").appendChild(row);
    }
  }

  $("notesCount").textContent = String(data.notes.length);
  if (!data.notes.length) empty($("notesList"), "Your saved notes appear here.");
  else {
    $("notesList").replaceChildren();
    for (const note of [...data.notes].reverse()) {
      const row = el("div", "list-item");
      const main = el("div", "list-item-main");
      main.appendChild(el("strong", "", note.text));
      main.appendChild(el("small", "", new Date(note.createdAt).toLocaleString()));
      row.append(main, makeDeleteButton("Delete note", () => {
        data.notes = data.notes.filter((entry) => entry.id !== note.id);
        persist(); renderLists(); showToast("Note deleted.");
      }));
      $("notesList").appendChild(row);
    }
  }

  if (!data.reminders.length) empty($("remindersList"), "No reminders yet.");
  else {
    $("remindersList").replaceChildren();
    for (const reminder of [...data.reminders].sort((a, b) => a.dueAt.localeCompare(b.dueAt))) {
      const row = el("div", "list-item");
      const main = el("div", "list-item-main");
      main.appendChild(el("strong", "", reminder.title));
      main.appendChild(el("small", "", formatDateTime(reminder.dueAt, reminder.timeZone || timeZone) + (reminder.done ? " · done" : "")));
      row.append(main, makeDeleteButton("Delete reminder", () => {
        data.reminders = data.reminders.filter((entry) => entry.id !== reminder.id);
        persist(); renderLists(); showToast("Reminder deleted.");
      }));
      $("remindersList").appendChild(row);
    }
  }

  const events = allEvents().sort((a, b) => a.startAt.localeCompare(b.startAt));
  $("calendarMode").textContent = isDemo ? "Demo calendar" : "Not connected";
  if (!events.length) empty($("eventsList"), isDemo ? "No sample events." : "Google Calendar is not connected.");
  else {
    $("eventsList").replaceChildren();
    for (const event of events) {
      const row = el("div", "list-item");
      const main = el("div", "list-item-main");
      main.appendChild(el("strong", "", event.title));
      main.appendChild(el("small", "", formatDateTime(event.startAt, event.timeZone || timeZone) + " · " + (event.demo ? "Sample" : event.calendar || "Local demo")));
      row.append(main);
      $("eventsList").appendChild(row);
    }
  }

  $("draftsCount").textContent = String(data.drafts.length);
  if (!data.drafts.length) empty($("draftsList"), "Drafts are saved locally and never sent.");
  else {
    $("draftsList").replaceChildren();
    for (const draft of [...data.drafts].reverse()) {
      const row = el("div", "list-item");
      const main = el("div", "list-item-main");
      main.appendChild(el("strong", "", draft.subject + " · " + draft.toName));
      main.appendChild(el("small", "", "LOCAL DRAFT · NOT SENT · " + draft.toEmail));
      main.appendChild(el("p", "draft-preview", draft.body));
      row.append(main, makeDeleteButton("Delete draft", () => {
        data.drafts = data.drafts.filter((entry) => entry.id !== draft.id);
        persist(); renderLists(); showToast("Local draft deleted.");
      }));
      $("draftsList").appendChild(row);
    }
  }
}
function updateModeUI() {
  $("modeBadge").textContent = isDemo ? "DEMO MODE" : "PERSONAL MODE";
  $("modeToggle").textContent = isDemo ? "Switch to personal mode" : "Switch to demo mode";
  $("connectionLabel").textContent = isDemo ? "Local demo workspace" : "Personal workspace";
  $("connectionSub").textContent = isDemo ? "Sample data · no account writes" : "Local data · BITTU sign-in needed for AI";
  $("assistantSubline").textContent = isDemo ? "Demo workspace · local actions" : "Personal workspace · local actions";
  $("providerSelect").disabled = isDemo || !providerChoices.length;
  $("providerStatus").textContent = isDemo ? "Demo replies · no provider call" : (providerChoices.length ? "Server-side provider routing" : "Sign in and configure a provider");
  $("calendarConnection").textContent = isDemo ? "Demo sample data only · not your account" : "Not connected · no calendar access";
  $("gmailConnection").textContent = "Not connected · local drafts only";
  renderLists();
}
function renderPending() {
  const action = pendingAction;
  $("pendingCard").hidden = !action;
  if (!action) {
    if (!$("followupCard").hidden) setVoiceState("idle", "Idle");
    return;
  }
  $("pendingTitle").textContent = "Schedule this meeting?";
  const attendee = action.attendee?.name || "Not selected";
  const fields = [
    ["Date & time", formatDateTime(action.startAt, action.timeZone)],
    ["Time zone", action.timeZone],
    ["Duration", action.durationMinutes + " minutes"],
    ["Calendar", "Demo calendar · this device"],
    ["Attendee", attendee + (action.attendee?.email ? " · " + action.attendee.email : "")]
  ];
  $("pendingDetails").replaceChildren();
  for (const [label, value] of fields) {
    $("pendingDetails").append(el("dt", "", label), el("dd", "", value));
  }
  setVoiceState("awaiting-confirmation", "Awaiting confirmation");
}
function showFollowup(result) {
  pendingFollowup = result;
  $("followupQuestion").textContent = result.question;
  $("followupChoices").replaceChildren();
  if (result.candidates?.length) {
    for (const contact of result.candidates) {
      const button = el("button", "choice-button");
      button.type = "button";
      button.append(el("span", "", contact.name), el("small", "", (contact.note || "Saved contact") + " · " + contact.email));
      button.addEventListener("click", () => {
        const resolved = resolveContactFollowup(pendingFollowup, contact);
        pendingFollowup = null;
        $("followupCard").hidden = true;
        handleIntent(resolved);
      });
      $("followupChoices").appendChild(button);
    }
  } else {
    $("followupChoices").appendChild(el("div", "empty-state", "Type the missing detail in the message box and send it."));
  }
  $("followupCard").hidden = false;
  setVoiceState("awaiting-confirmation", "Needs your input");
  reply(result.question, result.question);
}
function stageCalendarAction(intent) {
  if (!isDemo) {
    reply("Google Calendar is not connected. Switch to Demo mode to preview this workflow. No event was created.");
    return;
  }
  pendingAction = {
    ...intent,
    kind: "calendar.create",
    calendar: "Demo calendar",
    idempotencyKey: crypto.randomUUID(),
    confirmed: false
  };
  $("followupCard").hidden = true;
  renderPending();
  reply("I prepared the meeting. Review the date, time, time zone, duration and attendee, then confirm it on screen or say “confirm”.");
}
function createShoppingItems(items) {
  const added = items.map((text) => ({ id: crypto.randomUUID(), text }));
  data.shopping.push(...added);
  persist(); renderLists();
  const names = items.join(" and ");
  showToast("Added " + names + " to this device's shopping list.", () => {
    const ids = new Set(added.map((item) => item.id));
    data.shopping = data.shopping.filter((item) => !ids.has(item.id));
    persist(); renderLists(); showToast("Undo complete.");
  });
  reply("Added " + names + " to your shopping list on this device.");
}
function createNote(text) {
  data.notes.push({ id: crypto.randomUUID(), text, createdAt: new Date().toISOString() });
  persist(); renderLists();
  reply("Saved your note on this device.");
}
function createReminder(intent) {
  data.reminders.push({
    id: crypto.randomUUID(),
    title: intent.title,
    dueAt: intent.dueAt,
    timeZone: intent.timeZone,
    notified: false,
    done: false
  });
  persist(); renderLists();
  reply("Reminder saved for " + intent.displayTime + ". It only alerts while this page is open.");
}
function createDraft(intent) {
  const draft = {
    id: crypto.randomUUID(),
    toName: intent.recipient.name,
    toEmail: intent.recipient.email,
    subject: intent.subject || "Message from BITTU",
    body: intent.body,
    createdAt: new Date().toISOString(),
    sent: false
  };
  data.drafts.push(draft);
  persist(); renderLists();
  reply("Saved a local email draft for " + draft.toName + ". It was not sent and is not in Gmail.");
}
function confirmPendingAction() {
  if (!pendingAction) {
    reply("There is no pending action to confirm.");
    return;
  }
  if (!isDemo) {
    reply("Google Calendar is not connected. Nothing was changed.");
    return;
  }
  const key = pendingAction.idempotencyKey;
  const existing = data.events.find((event) => event.idempotencyKey === key);
  const duplicate = isDuplicateCalendarEvent(data.events, pendingAction);
  if (data.completedKeys.includes(key) || existing || duplicate) {
    pendingAction = null; renderPending(); renderLists();
    reply("This meeting was already added to the demo calendar. I did not create a duplicate.");
    return;
  }
  const event = {
    id: crypto.randomUUID(),
    idempotencyKey: key,
    title: pendingAction.title,
    startAt: pendingAction.startAt,
    durationMinutes: pendingAction.durationMinutes,
    timeZone: pendingAction.timeZone,
    attendee: pendingAction.attendee?.name || "You",
    calendar: "Demo calendar",
    demo: false
  };
  data.events.push(event);
  data.completedKeys.push(key);
  persist();
  pendingAction = null;
  renderPending(); renderLists();
  reply("Added the meeting to your local demo calendar. No real calendar event or invitation was sent.");
}
function cancelPendingAction() {
  const hadPending = Boolean(pendingAction || pendingFollowup);
  pendingAction = null;
  pendingFollowup = null;
  $("pendingCard").hidden = true;
  $("followupCard").hidden = true;
  setVoiceState("idle", "Idle");
  if (hadPending) reply("Cancelled. No pending action was executed.");
  else reply("There is nothing pending to cancel.");
}
function changePendingTime(intent) {
  if (!pendingAction) {
    reply("There is no pending meeting to edit.");
    return;
  }
  pendingAction = {
    ...pendingAction,
    hour: intent.hour,
    minute: intent.minute,
    startAt: intent.startAt,
    idempotencyKey: crypto.randomUUID(),
    confirmed: false
  };
  renderPending();
  reply("Updated the meeting time to " + formatDateTime(pendingAction.startAt, pendingAction.timeZone) + ". Please review and confirm again.");
}
function queryCalendar(range) {
  if (!isDemo) {
    reply("Google Calendar is not connected, so I can't read your real calendar. No account data was accessed.");
    return;
  }
  const now = getZonedParts(new Date(), timeZone);
  const events = allEvents().filter((event) => {
    const parts = getZonedParts(new Date(event.startAt), timeZone);
    const sameDate = parts.year === now.year && parts.month === now.month && parts.day === now.day;
    return sameDate && (range !== "afternoon" || parts.hour >= 12 && parts.hour < 18);
  }).sort((a, b) => a.startAt.localeCompare(b.startAt));
  if (!events.length) {
    reply("There are no sample events " + (range === "afternoon" ? "this afternoon" : "today") + " in the demo calendar.");
    return;
  }
  const detail = events.map((event) => formatTimeOnly(event.startAt) + " — " + event.title).join("\n");
  reply((isDemo ? "Demo calendar · " : "") + (range === "afternoon" ? "This afternoon" : "Today's events") + ":\n" + detail, events.length + " calendar " + (events.length === 1 ? "event" : "events") + " found in demo mode.");
}
function localDemoAnswer(text) {
  const lower = text.toLowerCase();
  if (/^(hi|hello|hey|namaste|नमस्ते)\b/.test(lower)) return "Hello! I'm BITTU. I can manage local notes, shopping lists and reminders, preview sample calendar meetings, and save unsent email drafts.";
  if (lower.includes("who are you") || lower.includes("your name")) return "I'm BITTU, your personal assistant workspace.";
  return "You're in Demo mode. I can demonstrate notes, shopping lists, reminders, sample calendar events and unsent email drafts. Switch to personal mode and sign in to use BITTU's configured AI provider.";
}
async function getAccessToken() {
  const { data: sessionData, error } = await supabase.auth.getSession();
  if (error) throw new Error("Could not check your BITTU sign-in. Open the main BITTU page and sign in again.");
  return sessionData.session?.access_token || null;
}
async function loadProviders() {
  if (isDemo) { updateModeUI(); return; }
  let token;
  try { token = await getAccessToken(); } catch (error) {
    $("providerStatus").textContent = error.message;
    updateModeUI();
    return;
  }
  if (!token) {
    providerChoices = [];
    $("providerStatus").textContent = "Sign in on the main BITTU page to use live AI.";
    updateModeUI();
    return;
  }
  try {
    const response = await fetch(API_BASE + "/providers", {
      headers: { Authorization: "Bearer " + token, Accept: "application/json" }
    });
    const payload = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(payload.detail || "Provider status unavailable.");
    providerChoices = Object.entries(payload.providers || {})
      .filter(([, status]) => status.available && status.enabled_for_routing)
      .map(([name]) => name);
    $("providerSelect").replaceChildren();
    const defaultOption = el("option", "", "Server default");
    defaultOption.value = "";
    $("providerSelect").appendChild(defaultOption);
    for (const name of providerChoices) {
      const option = el("option", "", PROVIDER_LABELS[name] || name);
      option.value = name;
      $("providerSelect").appendChild(option);
    }
    $("providerStatus").textContent = providerChoices.length
      ? "Available on BITTU server · keys stay server-side"
      : "No provider is currently available on the server.";
  } catch (error) {
    providerChoices = [];
    $("providerStatus").textContent = "Provider status unavailable: " + error.message;
  }
  updateModeUI();
}
async function askBittu(text) {
  if (isDemo) {
    reply(localDemoAnswer(text));
    return;
  }
  setVoiceState("working", "Working");
  let token;
  try { token = await getAccessToken(); }
  catch (error) { setVoiceState("error", "Connection error"); reply(error.message); return; }
  if (!token) {
    reply("Please sign in on the main BITTU page first. Your local notes and lists are still available.");
    return;
  }
  const button = $("sendButton");
  button.disabled = true;
  try {
    const response = await fetch(API_BASE + "/chat", {
      method: "POST",
      headers: {
        Authorization: "Bearer " + token,
        "Content-Type": "application/json",
        Accept: "application/json"
      },
      body: JSON.stringify({
        message: text,
        session_id: assistantSessionId(),
        request_id: crypto.randomUUID(),
        provider: $("providerSelect").value || null
      })
    });
    const payload = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(payload.detail || "BITTU server returned HTTP " + response.status + ".");
    if (payload.success !== true || !payload.answer) {
      const reason = payload.error_code || payload.provider || "provider_unavailable";
      throw new Error("The AI provider did not return a verified answer (" + reason + "). Check the provider settings or try later.");
    }
    reply(payload.answer);
  } catch (error) {
    setVoiceState("error", "Error");
    reply((error.message || "BITTU could not answer.") + " Your local notes, reminders and lists were not changed.");
  } finally {
    button.disabled = false;
  }
}
async function handleIntent(intent) {
  if (!intent || intent.type === "empty") return;
  setVoiceState("working", "Working");
  switch (intent.type) {
    case "control":
      if (intent.action === "stop-speaking") { stopSpeaking(); addMessage("Spoken reply stopped.", "system"); return; }
      if (intent.action === "read-back") {
        if (lastAnswer) { speak(lastAnswer); addMessage("Reading the last reply aloud.", "system"); }
        else reply("There is no reply to read back yet.");
        return;
      }
      if (intent.action === "cancel") { cancelPendingAction(); return; }
      if (intent.action === "confirm") { confirmPendingAction(); return; }
      break;
    case "shopping.add":
      createShoppingItems(intent.items); return;
    case "note.create":
      createNote(intent.text); return;
    case "reminder.create":
      createReminder(intent); return;
    case "calendar.query":
      queryCalendar(intent.range); return;
    case "calendar.propose":
      stageCalendarAction(intent.intent); return;
    case "calendar.adjust-time":
      changePendingTime(intent); return;
    case "email.draft":
      createDraft(intent); return;
    case "followup":
      showFollowup(intent); return;
    case "help":
      reply("I can add shopping items, save notes, set on-page reminders, show demo calendar events, prepare a meeting for confirmation, and create local unsent email drafts. Real Google Calendar and Gmail are not connected in this MVP.");
      return;
    case "question":
      await askBittu(intent.text); return;
    default:
      reply("I couldn't safely identify that action. Try a shorter request or type the details.");
      return;
  }
  setVoiceState("idle", "Idle");
}
function submitMessage(text) {
  const message = String(text || "").trim();
  if (!message) return;
  $("transcriptInput").value = "";
  addMessage(message, "user");
  if (pendingFollowup && pendingFollowup.originalText && !pendingFollowup.candidates?.length) {
    const combined = pendingFollowup.originalText + " " + message;
    pendingFollowup = null;
    $("followupCard").hidden = true;
    handleIntent(parseAssistantIntent(combined, { timeZone, contacts: isDemo ? sampleContacts : [], pendingAction }));
    return;
  }
  const intent = parseAssistantIntent(message, {
    timeZone,
    contacts: isDemo ? sampleContacts : [],
    pendingAction
  });
  handleIntent(intent);
}
function startListening() {
  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SpeechRecognition) {
    setVoiceState("error", "Unsupported");
    $("microphoneHelp").textContent = "Speech recognition is not supported in this browser. Type your message instead, or try a supported browser with microphone permission.";
    showToast("Voice recognition is unavailable. Typed input is ready.");
    return;
  }
  if (isListening && recognition) {
    recognition.stop();
    return;
  }
  try {
    recognition = new SpeechRecognition();
    recognition.lang = $("languageSelect").value;
    recognition.continuous = false;
    recognition.interimResults = true;
    recognition.maxAlternatives = 1;
    recognition.onstart = () => {
      isListening = true;
      $("micButton").classList.add("is-listening");
      $("micButtonLabel").textContent = "Listening · tap to stop";
      $("microphoneHelp").textContent = "Microphone is active for this push-to-talk session only. Tap again to stop; review the transcript before sending.";
      setVoiceState("listening", "Listening");
    };
    recognition.onresult = (event) => {
      setVoiceState("transcribing", "Transcribing");
      let transcript = "";
      for (let i = 0; i < event.results.length; i += 1) transcript += event.results[i][0].transcript;
      $("transcriptInput").value = transcript.trim();
      $("microphoneHelp").textContent = "Transcript ready to edit. BITTU will not submit it until you tap Send.";
    };
    recognition.onerror = (event) => {
      const messages = {
        "not-allowed": "Microphone permission was denied. Allow microphone access in browser settings, or type your message.",
        "service-not-allowed": "The browser speech service is blocked. Type your message instead.",
        "audio-capture": "No usable microphone was found. Check the microphone connection or type your message.",
        "network": "Speech recognition could not reach the browser speech service. Check your connection or type your message.",
        "no-speech": "I didn't hear speech. Tap Push to talk and try again, or type your message.",
        "aborted": "Voice input was stopped."
      };
      const help = messages[event.error] || "Voice input failed. Please type your message instead.";
      $("microphoneHelp").textContent = help;
      setVoiceState(event.error === "aborted" ? "idle" : "error", event.error === "aborted" ? "Idle" : "Voice error");
      if (event.error !== "aborted") showToast(help);
    };
    recognition.onend = () => {
      isListening = false;
      $("micButton").classList.remove("is-listening");
      $("micButtonLabel").textContent = "Push to talk";
      if ($("voiceState").dataset.state === "listening" || $("voiceState").dataset.state === "transcribing") setVoiceState("idle", "Idle");
    };
    recognition.start();
  } catch {
    isListening = false;
    setVoiceState("error", "Voice error");
    $("microphoneHelp").textContent = "Could not start voice input. Check browser microphone permission or type your message.";
  }
}
function checkDueReminders() {
  const now = Date.now();
  const due = data.reminders.filter((reminder) => !reminder.done && !reminder.notified && new Date(reminder.dueAt).getTime() <= now);
  if (!due.length) return;
  for (const reminder of due) {
    reminder.notified = true;
    if ("Notification" in window && Notification.permission === "granted") {
      try { new Notification("BITTU reminder", { body: reminder.title }); } catch { showToast("Reminder: " + reminder.title); }
    } else {
      showToast("Reminder: " + reminder.title);
    }
  }
  persist(); renderLists();
}
function initEvents() {
  $("micButton").addEventListener("click", startListening);
  $("sendButton").addEventListener("click", () => submitMessage($("transcriptInput").value));
  $("transcriptInput").addEventListener("keydown", (event) => {
    if (event.key === "Enter" && !event.shiftKey) { event.preventDefault(); submitMessage($("transcriptInput").value); }
  });
  $("stopSpeakingButton").addEventListener("click", stopSpeaking);
  $("readBackButton").addEventListener("click", () => {
    if (lastAnswer) speak(lastAnswer);
    else showToast("There is no reply to read back yet.");
  });
  $("confirmAction").addEventListener("click", confirmPendingAction);
  $("cancelAction").addEventListener("click", cancelPendingAction);
  $("undoButton").addEventListener("click", () => {
    if (undoHandler) undoHandler();
    undoHandler = null; $("undoButton").hidden = true;
  });
  for (const button of document.querySelectorAll("[data-prompt]")) {
    button.addEventListener("click", () => {
      $("transcriptInput").value = button.dataset.prompt || "";
      $("transcriptInput").focus();
    });
  }
  $("modeToggle").addEventListener("click", async () => {
    isDemo = !isDemo;
    localStorage.setItem(MODE_KEY, isDemo ? "demo" : "personal");
    updateModeUI();
    if (!isDemo) await loadProviders();
    else {
      providerChoices = [];
      $("providerSelect").replaceChildren(el("option", "", "Demo mode"));
      $("providerSelect").disabled = true;
      showToast("Demo mode active. Sample events are not real calendar data.");
    }
  });
  $("saveTimeZone").addEventListener("click", () => {
    const candidate = $("timeZoneInput").value.trim();
    try {
      new Intl.DateTimeFormat("en-US", { timeZone: candidate });
      timeZone = candidate;
      localStorage.setItem("bittu_flow_timezone_v1", timeZone);
      renderLists();
      showToast("Time zone saved: " + timeZone);
    } catch {
      showToast("That time zone is not recognized. Example: Asia/Kolkata.");
    }
  });
  $("notificationsButton").addEventListener("click", async () => {
    if (!("Notification" in window)) {
      showToast("Notifications are not supported here. Reminders will appear in this page while it is open.");
      return;
    }
    const permission = await Notification.requestPermission();
    showToast(permission === "granted" ? "Browser notifications enabled for this page." : "Notifications were not enabled. Reminders will appear here while the page is open.");
  });
  $("clearLocalData").addEventListener("click", () => {
    if (!window.confirm("Clear this device's BITTU Flow notes, lists, reminders, demo events and local drafts? This cannot be undone.")) return;
    data = blankState();
    pendingAction = null;
    pendingFollowup = null;
    localStorage.removeItem(ASSISTANT_STORAGE_KEY);
    $("pendingCard").hidden = true;
    $("followupCard").hidden = true;
    renderLists();
    showToast("Local BITTU Flow data cleared.");
    addMessage("Local notes, lists, reminders, demo events and drafts were cleared from this browser.", "system");
  });
  document.querySelectorAll(".nav-link").forEach((link) => {
    link.addEventListener("click", () => {
      document.querySelectorAll(".nav-link").forEach((item) => item.classList.remove("active"));
      link.classList.add("active");
    });
  });
}
async function initialize() {
  $("timeZoneInput").value = timeZone;
  $("providerSelect").replaceChildren(el("option", "", "Demo mode"));
  initEvents();
  updateModeUI();
  setVoiceState("idle", "Idle");
  const isSpeechSupported = Boolean(window.SpeechRecognition || window.webkitSpeechRecognition);
  if (!isSpeechSupported) {
    $("microphoneHelp").textContent = "This browser does not support speech recognition. Typed input is fully available.";
    $("micButton").title = "Speech recognition is not supported in this browser";
  }
  if ("speechSynthesis" in window) {
    $("stopSpeakingButton").disabled = false;
  } else {
    $("readBackButton").disabled = true;
    $("stopSpeakingButton").disabled = true;
  }
  if (!isDemo) await loadProviders();
  reminderTimer = window.setInterval(checkDueReminders, 15000);
  checkDueReminders();
}
window.addEventListener("pagehide", () => {
  if (recognition && isListening) {
    try { recognition.stop(); } catch {}
  }
  if ("speechSynthesis" in window) window.speechSynthesis.cancel();
  if (reminderTimer) window.clearInterval(reminderTimer);
});
initialize();
