import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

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
const sessionKey = "bittu_web_session_v1";

function getSessionId() {
  let id = localStorage.getItem(sessionKey);
  if (!id) {
    id = "bittu-v2-owner-" + crypto.randomUUID();
    localStorage.setItem(sessionKey, id);
  }
  return id;
}

function showMessage(target, text, isError = true) {
  target.textContent = text;
  target.style.color = isError ? "#ffbd91" : "#8fe0b8";
}

function showSignedIn(session) {
  authPanel.hidden = Boolean(session);
  chatPanel.hidden = !session;
  $("connection").textContent = session ? "Signed in" : "Account required";
  $("connection").classList.toggle("online", Boolean(session));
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
      // Ignore malformed source URLs; never turn untrusted text into HTML.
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
    const { data, error } = await supabase.functions.invoke("delete-bittu-account", {
      body: {}
    });
    if (error) throw error;
    if (!data?.success) throw new Error("The server did not confirm account deletion.");

    // The Auth user is gone; clear only this browser's local session and chat ID.
    try { await supabase.auth.signOut({ scope: "local" }); } catch (_) {}
    localStorage.removeItem(sessionKey);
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
  addBubble(message, "user");
  $("prompt").value = "";
  const pending = addBubble("BITTU soch raha hai…", "assistant");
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
        session_id: getSessionId(),
        request_id: crypto.randomUUID()
      })
    });
    const payload = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(payload.detail || "Server error (" + response.status + ")");
    renderAssistantAnswer(pending, payload.answer || "BITTU se response nahi mila.");
  } catch (error) {
    pending.textContent = "Message send nahi hua.";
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
