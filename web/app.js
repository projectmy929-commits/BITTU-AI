import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { normalizeChatStore, makeConversationTitle } from "./chat-history.mjs";

const SUPABASE_URL = "https://pwxnrkaqgqpktyflmvxq.supabase.co";
const SUPABASE_PUBLISHABLE_KEY = "sb_publishable_s0cWWKgXsXUBzcNKjLnxoA_9Z__-qlN";
const API_BASE = "https://bittu-ai.onrender.com";
const supabase = createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY, {
  auth: { persistSession: true, autoRefreshToken: true, detectSessionInUrl: true }
});

const $ = (id) => document.getElementById(id);
const authPanel = $("authPanel");
const chatPanel = $("chatPanel");
const authMessage = $("authMessage");
const chatMessage = $("chatMessage");
const resetPanel = $("resetPanel");
const messages = $("messages");
const CHAT_STORAGE_PREFIX = "bittu_chat_history_v2_";
const MAX_CHAT_COUNT = 60;
let currentUserId = "";
let conversations = [];
let activeConversationId = null;

function storageKey(userId = currentUserId) {
  return CHAT_STORAGE_PREFIX + userId;
}
function newConversation() {
  const now = Date.now();
  return {
    id: "bittu-v2-owner-" + crypto.randomUUID(),
    title: "New chat",
    createdAt: now,
    updatedAt: now,
    messages: []
  };
}
function activeConversation() {
  return conversations.find((item) => item.id === activeConversationId) || null;
}
function saveChatStore() {
  if (!currentUserId) return;
  try {
    const store = normalizeChatStore({ activeId: activeConversationId, conversations });
    localStorage.setItem(storageKey(), JSON.stringify(store));
  } catch {
    showMessage(chatMessage, "Device storage full or unavailable. Older chats may not be saved.");
  }
}
function loadChatStore(userId) {
  currentUserId = userId || "";
  conversations = [];
  activeConversationId = null;
  if (!currentUserId) return;
  try {
    const raw = localStorage.getItem(storageKey());
    if (raw) {
      const parsed = normalizeChatStore(JSON.parse(raw));
      conversations = parsed.conversations;
      activeConversationId = parsed.activeId;
    }
  } catch {
    conversations = [];
    activeConversationId = null;
  }
  if (!activeConversation()) {
    const fresh = newConversation();
    conversations.unshift(fresh);
    activeConversationId = fresh.id;
  }
  saveChatStore();
  renderHistory();
  renderConversation();
}
function showMessage(target, text, isError = true) {
  target.textContent = text;
  target.style.color = isError ? "#ffbd91" : "#8fe0b8";
}
function setHistoryOpen(open) {
  const sidebar = $("historySidebar");
  const backdrop = $("sidebarBackdrop");
  sidebar.classList.toggle("open", open);
  backdrop.hidden = !open;
  $("historyToggle").setAttribute("aria-expanded", String(open));
  document.body.classList.toggle("history-open", open);
}
function showSignedIn(session) {
  authPanel.hidden = Boolean(session);
  chatPanel.hidden = !session;
  $("connection").textContent = session ? "Signed in" : "Account required";
  $("connection").classList.toggle("online", Boolean(session));
  const userId = session?.user?.id || "";
  if (userId !== currentUserId) {
    if (userId) loadChatStore(userId);
    else {
      currentUserId = "";
      conversations = [];
      activeConversationId = null;
      messages.replaceChildren();
      renderHistory();
      renderWelcome();
    }
  }
}
function renderAssistantAnswer(node, answer) {
  const sourceMatch = /^Sources:\s*$/im.exec(answer);
  if (!sourceMatch) {
    node.textContent = answer;
    return;
  }
  const answerText = answer.slice(0, sourceMatch.index).trimEnd();
  const sourceText = answer.slice(sourceMatch.index + sourceMatch[0].length);
  node.textContent = answerText;
  const sourceLines = sourceText.split(/\r?\n/);
  const section = document.createElement("div");
  section.className = "sources";
  const heading = document.createElement("strong");
  heading.textContent = "Sources";
  section.appendChild(heading);
  for (const line of sourceLines) {
    const match = /^\s*-\s*(.*?)\s+—\s+(https?:\/\/\S+)\s*$/.exec(line);
    if (!match) continue;
    try {
      const url = new URL(match[2]);
      if (url.protocol !== "https:" && url.protocol !== "http:") continue;
      const link = document.createElement("a");
      link.href = url.href;
      link.target = "_blank";
      link.rel = "noopener noreferrer";
      link.textContent = match[1] || url.hostname;
      section.appendChild(link);
    } catch {
      // Malformed URLs remain plain text; no untrusted HTML is injected.
    }
  }
  if (section.querySelector("a")) node.appendChild(section);
}
function addBubble(text, role) {
  const node = document.createElement("div");
  node.className = "bubble " + role;
  node.textContent = text;
  messages.appendChild(node);
  messages.scrollTop = messages.scrollHeight;
  return node;
}
function renderWelcome() {
  $("welcomeState").hidden = messages.childElementCount > 0;
}
function renderConversation() {
  const conversation = activeConversation();
  messages.replaceChildren();
  $("chatCurrentTitle").textContent = conversation?.title || "New chat";
  if (conversation) {
    for (const item of conversation.messages) {
      const node = addBubble(item.text, item.role);
      if (item.role === "assistant") renderAssistantAnswer(node, item.text);
    }
  }
  renderWelcome();
  if (conversation && conversation.messages.length) messages.scrollTop = messages.scrollHeight;
  renderHistory();
}
function renderHistory() {
  const list = $("chatHistory");
  if (!list) return;
  list.replaceChildren();
  const sorted = [...conversations].sort((a, b) => b.updatedAt - a.updatedAt);
  if (!sorted.length) {
    const empty = document.createElement("p");
    empty.className = "history-empty";
    empty.textContent = "Your conversations will appear here.";
    list.appendChild(empty);
    return;
  }
  for (const conversation of sorted.slice(0, MAX_CHAT_COUNT)) {
    const row = document.createElement("div");
    row.className = "history-row" + (conversation.id === activeConversationId ? " active" : "");
    const select = document.createElement("button");
    select.type = "button";
    select.className = "history-item";
    select.setAttribute("aria-current", conversation.id === activeConversationId ? "page" : "false");
    const title = document.createElement("span");
    title.className = "history-title";
    title.textContent = conversation.title || "New chat";
    const meta = document.createElement("small");
    meta.textContent = new Date(conversation.updatedAt).toLocaleDateString(undefined, { day:"numeric", month:"short" });
    select.append(title, meta);
    select.addEventListener("click", () => {
      activeConversationId = conversation.id;
      saveChatStore();
      renderConversation();
      setHistoryOpen(false);
    });
    const remove = document.createElement("button");
    remove.type = "button";
    remove.className = "history-delete";
    remove.textContent = "×";
    remove.setAttribute("aria-label", "Delete chat: " + (conversation.title || "New chat"));
    remove.title = "Delete chat";
    remove.addEventListener("click", () => {
      conversations = conversations.filter((item) => item.id !== conversation.id);
      if (activeConversationId === conversation.id) {
        const next = conversations.sort((a, b) => b.updatedAt - a.updatedAt)[0] || newConversation();
        if (!conversations.some((item) => item.id === next.id)) conversations.unshift(next);
        activeConversationId = next.id;
      }
      saveChatStore();
      renderConversation();
    });
    row.append(select, remove);
    list.appendChild(row);
  }
}
function startNewChat() {
  const current = activeConversation();
  if (current && current.messages.length === 0 && current.title === "New chat") {
    setHistoryOpen(false);
    $("prompt").focus();
    return;
  }
  const conversation = newConversation();
  conversations.unshift(conversation);
  conversations = conversations.slice(0, MAX_CHAT_COUNT);
  activeConversationId = conversation.id;
  saveChatStore();
  renderConversation();
  setHistoryOpen(false);
  $("prompt").focus();
}

async function syncSession() {
  const { data, error } = await supabase.auth.getSession();
  if (error) showMessage(authMessage, error.message);
  showSignedIn(data.session);
}
await syncSession();

$("authForm").addEventListener("submit", async (event) => {
  event.preventDefault();
  const email = $("email").value.trim().toLowerCase();
  const password = $("password").value;
  $("signIn").disabled = true;
  showMessage(authMessage, "Signing in…", false);
  const { data, error } = await supabase.auth.signInWithPassword({ email, password });
  $("signIn").disabled = false;
  if (error) return showMessage(authMessage, error.message);
  showSignedIn(data.session);
  showMessage(authMessage, "Signed in successfully.", false);
});

$("signUp").addEventListener("click", async () => {
  const email = $("email").value.trim().toLowerCase();
  const password = $("password").value;
  if (!email || password.length < 6) return showMessage(authMessage, "Email aur kam se kam 6-character password enter karein.");
  const { data, error } = await supabase.auth.signUp({
    email, password,
    options: { emailRedirectTo: window.location.origin + window.location.pathname }
  });
  if (error) return showMessage(authMessage, error.message);
  if (data.session) {
    showSignedIn(data.session);
    showMessage(authMessage, "Account created. BITTU ready hai.", false);
  } else {
    showMessage(authMessage, "Account created. Email inbox/Spam se verify karke sign in karein.", false);
  }
});

$("forgot").addEventListener("click", async () => {
  const email = $("email").value.trim().toLowerCase();
  if (!email) return showMessage(authMessage, "Pehle email address enter karein.");
  const { error } = await supabase.auth.resetPasswordForEmail(email, {
    redirectTo: window.location.origin + window.location.pathname + "#reset"
  });
  if (error) return showMessage(authMessage, error.message);
  showMessage(authMessage, "Agar account maujood hai, password reset email bhej diya gaya hai.", false);
});

$("signOut").addEventListener("click", async () => {
  const { error } = await supabase.auth.signOut();
  if (error) showMessage(chatMessage, error.message);
  showSignedIn(null);
});

$("deleteAccount").addEventListener("click", async () => {
  const confirmed = window.confirm(
    "Permanently delete your BITTU account, cloud chats, saved cloud memory and request records? This cannot be undone."
  );
  if (!confirmed) return;
  const button = $("deleteAccount");
  button.disabled = true;
  button.textContent = "Deleting…";
  showMessage(chatMessage, "Securely deleting your BITTU account…", false);
  try {
    const { data, error } = await supabase.functions.invoke("delete-bittu-account", { body: {} });
    if (error) throw error;
    if (!data?.success) throw new Error("The server did not confirm account deletion.");
    try { await supabase.auth.signOut({ scope: "local" }); } catch (_) {}
    if (currentUserId) localStorage.removeItem(storageKey());
    currentUserId = "";
    conversations = [];
    activeConversationId = null;
    messages.replaceChildren();
    $("prompt").value = "";
    showSignedIn(null);
    showMessage(authMessage, "Your BITTU account and associated cloud data were deleted.", false);
  } catch (error) {
    showMessage(chatMessage, error?.message || "Account deletion failed. Please retry.");
  } finally {
    button.disabled = false;
    button.textContent = "Delete account";
  }
});

$("newChat").addEventListener("click", startNewChat);
$("historyToggle").addEventListener("click", () => setHistoryOpen(true));
$("closeHistory").addEventListener("click", () => setHistoryOpen(false));
$("sidebarBackdrop").addEventListener("click", () => setHistoryOpen(false));
$("prompt").addEventListener("input", () => {
  const field = $("prompt");
  field.style.height = "auto";
  field.style.height = Math.min(field.scrollHeight, 170) + "px";
});
$("prompt").addEventListener("keydown", (event) => {
  if (event.key === "Enter" && !event.shiftKey && !event.isComposing) {
    event.preventDefault();
    $("chatForm").requestSubmit();
  }
});
document.querySelectorAll("[data-prompt]").forEach((button) => {
  button.addEventListener("click", () => {
    $("prompt").value = button.dataset.prompt || "";
    $("prompt").focus();
    $("prompt").dispatchEvent(new Event("input"));
  });
});

$("chatForm").addEventListener("submit", async (event) => {
  event.preventDefault();
  const message = $("prompt").value.trim();
  if (!message) return;
  const { data } = await supabase.auth.getSession();
  const accessToken = data.session?.access_token;
  if (!accessToken) {
    showSignedIn(null);
    return showMessage(chatMessage, "Session expire ho gaya. Dobara sign in karein.");
  }
  let conversation = activeConversation();
  if (!conversation) {
    conversation = newConversation();
    conversations.unshift(conversation);
    activeConversationId = conversation.id;
  }
  if (!conversation.messages.length) conversation.title = makeConversationTitle(message);
  conversation.messages.push({ role:"user", text:message, createdAt:Date.now() });
  conversation.updatedAt = Date.now();
  $("prompt").value = "";
  $("prompt").style.height = "auto";
  addBubble(message, "user");
  renderWelcome();
  $("chatCurrentTitle").textContent = conversation.title;
  renderHistory();
  saveChatStore();
  const pending = addBubble("BITTU soch raha hai…", "assistant pending");
  $("send").disabled = true;
  showMessage(chatMessage, "", false);
  try {
    const response = await fetch(API_BASE + "/chat", {
      method: "POST",
      headers: {
        "Authorization": "Bearer " + accessToken,
        "Content-Type": "application/json",
        "Accept": "application/json"
      },
      body: JSON.stringify({
        message,
        session_id: conversation.id,
        request_id: crypto.randomUUID()
      })
    });
    const payload = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(payload.detail || "Server error (" + response.status + ")");
    const answer = typeof payload.answer === "string" && payload.answer.trim()
      ? payload.answer
      : "BITTU se response nahi mila.";
    pending.classList.remove("pending");
    renderAssistantAnswer(pending, answer);
    conversation.messages.push({ role:"assistant", text:answer, createdAt:Date.now() });
    conversation.updatedAt = Date.now();
    saveChatStore();
    renderHistory();
  } catch (error) {
    pending.remove();
    showMessage(chatMessage, error.message || "Network error. Please try again.");
  } finally {
    $("send").disabled = false;
    messages.scrollTop = messages.scrollHeight;
  }
});

supabase.auth.onAuthStateChange((event, session) => {
  if (event === "PASSWORD_RECOVERY") {
    authPanel.hidden = false;
    $("authForm").hidden = true;
    resetPanel.hidden = false;
    $("connection").textContent = "Password recovery";
    $("connection").classList.remove("online");
    return;
  }
  showSignedIn(session);
});

resetPanel.addEventListener("submit", async (event) => {
  event.preventDefault();
  const password = $("newPassword").value;
  if (password.length < 6) return showMessage(authMessage, "Password kam se kam 6 characters ka hona chahiye.");
  const { error } = await supabase.auth.updateUser({ password });
  if (error) return showMessage(authMessage, error.message);
  resetPanel.hidden = true;
  $("authForm").hidden = false;
  showMessage(authMessage, "Password update ho gaya. Ab sign in karein.", false);
  await supabase.auth.signOut();
  showSignedIn(null);
});
