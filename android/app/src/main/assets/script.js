const input = document.getElementById("message");
const messages = document.getElementById("messages");
const sendBtn = document.getElementById("send");
const micBtn = document.getElementById("micBtn");
const menuBtn = document.getElementById("menuBtn");
const closeSidebar = document.getElementById("closeSidebar");
const sidebar = document.getElementById("sidebar");
const overlay = document.getElementById("overlay");
const historyList = document.getElementById("historyList");
const newChatBtn = document.getElementById("newChatBtn");
const clearAllBtn = document.getElementById("clearAll");
const chatTitle = document.getElementById("chatTitle");

const keyModal = document.getElementById("keyModal");
const apiKeyInput = document.getElementById("apiKeyInput");
const saveKeyBtn = document.getElementById("saveKeyBtn");
const closeKeyModal = document.getElementById("closeKeyModal");
const liveBadge = document.getElementById("liveBadge");
const openKeyBtn = document.getElementById("openKeyBtn");

let GEMINI_API_KEY = localStorage.getItem("syed_api_key") || "";

const PREFERRED_MODELS = [
  "gemini-2.5-flash",
  "gemini-2.5-flash-lite",
  "gemini-2.0-flash",
  "gemini-2.0-flash-lite",
  "gemini-2.5-pro"
];

let sessions = JSON.parse(localStorage.getItem("syed_sessions")) || [];
let currentId = localStorage.getItem("syed_current_id") || null;

if (!currentId || !sessions.find(s => s.id === currentId)) {
  createNewSession();
}

function openKeyPopup() {
  apiKeyInput.value = GEMINI_API_KEY;
  keyModal.style.display = "flex";
}

saveKeyBtn.onclick = () => {
  const val = apiKeyInput.value.trim();
  if (val) {
    GEMINI_API_KEY = val;
    localStorage.setItem("syed_api_key", GEMINI_API_KEY);
    keyModal.style.display = "none";
    liveBadge.textContent = "Live ✓";
  }
};

closeKeyModal.onclick = () => { keyModal.style.display = "none"; };
liveBadge.onclick = openKeyPopup;
openKeyBtn.onclick = () => { toggleSidebar(false); openKeyPopup(); };

function createNewSession() {
  const newSession = { id: "task_" + Date.now(), title: "New Task", msgs: [] };
  sessions.unshift(newSession);
  currentId = newSession.id;
  saveSessions();
  renderChat();
  renderSidebar();
}

function saveSessions() {
  localStorage.setItem("syed_sessions", JSON.stringify(sessions));
  localStorage.setItem("syed_current_id", currentId);
}

function getCurrentSession() {
  return sessions.find(s => s.id === currentId);
}

function renderSidebar() {
  historyList.innerHTML = "";
  sessions.forEach(s => {
    const item = document.createElement("div");
    item.className = "history-item" + (s.id === currentId ? " active" : "");
    item.textContent = "📁 " + s.title;
    item.onclick = () => {
      currentId = s.id;
      saveSessions();
      renderChat();
      renderSidebar();
      toggleSidebar(false);
    };
    historyList.appendChild(item);
  });
}

function renderChat() {
  const session = getCurrentSession();
  chatTitle.innerHTML = session.title === "New Task" ? 'SYED <span>AI</span>' : session.title;
  messages.innerHTML = '<div class="ai-msg">Hello Boss! Main SYED AI (powered by Sam) hoon. Bataiye aaj kya kaam karna hai?</div>';

  session.msgs.forEach(m => {
    const div = document.createElement("div");
    div.className = m.role === "user" ? "user" : "ai-msg";
    div.textContent = m.text;
    messages.appendChild(div);
  });
  messages.scrollTop = messages.scrollHeight;
  if (GEMINI_API_KEY) liveBadge.textContent = "Live ✓";
}

async function getAvailableModels() {
  try {
    const res = await fetch(`https://generativelanguage.googleapis.com/v1beta/models?key=${GEMINI_API_KEY}`);
    const data = await res.json();
    if (data.models) {
      const supported = data.models
        .filter(m => m.supportedGenerationMethods && m.supportedGenerationMethods.includes("generateContent"))
        .map(m => m.name.replace("models/", ""))
        .filter(name => name.includes("gemini") && !name.includes("embedding") && !name.includes("imagen"));
      if (supported.length > 0) {
        const ordered = PREFERRED_MODELS.filter(p => supported.includes(p));
        const rest = supported.filter(s => !ordered.includes(s));
        return [...ordered, ...rest];
      }
    }
  } catch (e) {}
  return PREFERRED_MODELS;
}

async function askWithFallback(conversationHistory) {
  const modelsToTry = await getAvailableModels();
  let lastError = "Server busy";

  for (const model of modelsToTry.slice(0, 6)) {
    try {
      const url = `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${GEMINI_API_KEY}`;
      const res = await fetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          systemInstruction: {
            parts: [{ text: "You are SYED (Sam), a smart, loyal personal AI assistant like JARVIS. Address the user as Boss naturally, and reply concisely in Hindi, Hinglish, or English matching the user's language." }]
          },
          contents: conversationHistory
        })
      });
      const data = await res.json();
      if (!data.error && data?.candidates?.[0]?.content?.parts?.[0]?.text) {
        return data.candidates[0].content.parts[0].text;
      }
      lastError = data?.error?.message || lastError;
    } catch (e) {
      lastError = e.message;
    }
  }
  throw new Error(lastError);
}

async function sendMessage() {
  if (!GEMINI_API_KEY) {
    openKeyPopup();
    return;
  }

  const text = input.value.trim();
  if (!text) return;

  const session = getCurrentSession();
  if (session.msgs.length === 0) {
    session.title = text.slice(0, 26) + (text.length > 26 ? "..." : "");
  }

  session.msgs.push({ role: "user", text: text });
  input.value = "";
  renderChat();
  renderSidebar();

  const typing = document.createElement("div");
  typing.className = "ai-msg";
  typing.textContent = "Thinking...";
  messages.appendChild(typing);
  messages.scrollTop = messages.scrollHeight;

  try {
    const historyPayload = session.msgs.slice(-10).map(m => ({
      role: m.role === "user" ? "user" : "model",
      parts: [{ text: m.text }]
    }));

    const reply = await askWithFallback(historyPayload);
    session.msgs.push({ role: "ai", text: reply });
  } catch (err) {
    session.msgs.push({ role: "ai", text: "Boss, error aaya: " + err.message });
  }

  saveSessions();
  renderChat();
}

function toggleSidebar(open) {
  sidebar.classList.toggle("open", open);
  overlay.classList.toggle("show", open);
}

menuBtn.onclick = () => toggleSidebar(true);
closeSidebar.onclick = () => toggleSidebar(false);
overlay.onclick = () => toggleSidebar(false);

newChatBtn.onclick = () => { createNewSession(); toggleSidebar(false); };
clearAllBtn.onclick = () => {
  sessions = [];
  createNewSession();
  toggleSidebar(false);
};

micBtn.onclick = () => {
  if (window.Android && window.Android.startVoice) {
    micBtn.classList.add("listening");
    input.placeholder = "Listening...";
    window.Android.startVoice();
    return;
  }
};

function onVoiceResult(text) {
  input.value = text;
  micBtn.classList.remove("listening");
  input.placeholder = "Message SYED...";
}

function onVoiceError() {
  micBtn.classList.remove("listening");
  input.placeholder = "Message SYED...";
}

sendBtn.onclick = sendMessage;
input.addEventListener("keypress", (e) => { if (e.key === "Enter") sendMessage(); });

renderSidebar();
renderChat();
