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
const toolsPanel = $("toolsPanel");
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
  toolsPanel.hidden = !session;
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


async function getAccessToken() {
  const { data, error } = await supabase.auth.getSession();
  if (error) throw new Error(error.message);
  const token = data.session?.access_token;
  if (!token) throw new Error("Sign in again to use BITTU tools.");
  return token;
}

async function apiRequest(path, body = null) {
  const token = await getAccessToken();
  const response = await fetch(API_BASE + path, {
    method: body === null ? "GET" : "POST",
    headers: {
      "Authorization": "Bearer " + token,
      "Accept": "application/json",
      ...(body === null ? {} : { "Content-Type": "application/json" })
    },
    ...(body === null ? {} : { body: JSON.stringify(body) })
  });
  const payload = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(payload.detail || "BITTU API error (" + response.status + ")");
  return payload;
}

function showToolOutput(id, value, error = false) {
  const node = $(id);
  node.textContent = typeof value === "string" ? value : JSON.stringify(value, null, 2);
  node.classList.toggle("tool-error", error);
}

function readDataUrl(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("File read nahi ho paayi."));
    reader.onload = () => resolve(String(reader.result || ""));
    reader.readAsDataURL(file);
  });
}

$("refreshRuntime").addEventListener("click", async () => {
  showToolOutput("runtimeOutput", "Checking runtime…");
  try {
    const result = await apiRequest("/compute");
    showToolOutput("runtimeOutput", result);
  } catch (error) {
    showToolOutput("runtimeOutput", error.message, true);
  }
});

$("extractPdf").addEventListener("click", async () => {
  const file = $("pdfFile").files?.[0];
  if (!file) return showToolOutput("pdfOutput", "Pehle PDF select karein.", true);
  if (file.size > 8 * 1024 * 1024) return showToolOutput("pdfOutput", "PDF limit 8 MB hai.", true);
  showToolOutput("pdfOutput", "PDF extract ho rahi hai…");
  try {
    const dataUrl = await readDataUrl(file);
    const result = await apiRequest("/pdf/extract", { pdf_base64: dataUrl.split(",")[1] || "" });
    showToolOutput("pdfOutput", result.text || "Is PDF se selectable text nahi mila. Scanned PDF ko OCR chahiye.");
  } catch (error) {
    showToolOutput("pdfOutput", error.message, true);
  }
});

$("analyzeImage").addEventListener("click", async () => {
  const file = $("visionFile").files?.[0];
  if (!file) return showToolOutput("visionOutput", "Pehle image select karein.", true);
  if (file.size > 4 * 1024 * 1024) return showToolOutput("visionOutput", "Image limit 4 MB hai.", true);
  showToolOutput("visionOutput", "Image analyze ho rahi hai…");
  try {
    const imageData = await readDataUrl(file);
    const result = await apiRequest("/vision/analyze", {
      image_base64: imageData,
      prompt: $("visionPrompt").value.trim() || "Describe this image."
    });
    showToolOutput("visionOutput", result.answer || result);
  } catch (error) {
    showToolOutput("visionOutput", error.message, true);
  }
});

$("planTask").addEventListener("click", async () => {
  const task = $("agentTask").value.trim();
  if (!task) return showToolOutput("agentOutput", "Task likhein.", true);
  showToolOutput("agentOutput", "Plan ban raha hai…");
  try {
    const result = await apiRequest("/agent/plan", { task });
    showToolOutput("agentOutput", result);
  } catch (error) {
    showToolOutput("agentOutput", error.message, true);
  }
});

$("runCalculator").addEventListener("click", async () => {
  const expression = $("calcExpression").value.trim();
  if (!expression) return showToolOutput("calcOutput", "Calculation enter karein.", true);
  showToolOutput("calcOutput", "Calculating…");
  try {
    const result = await apiRequest("/agent/tool", {
      tool_name: "calculator",
      arguments: { expression }
    });
    showToolOutput("calcOutput", result.result);
  } catch (error) {
    showToolOutput("calcOutput", error.message, true);
  }
});
