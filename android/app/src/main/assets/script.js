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
const voiceToggle = document.getElementById("voiceToggle");
const arcCore = document.getElementById("arcCore");
const statusText = document.getElementById("statusText");

let GEMINI_API_KEY = localStorage.getItem("syed_api_key") || "";
let voiceEnabled = localStorage.getItem("syed_voice") !== "off";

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

function updateStatus(text, active = false) {
  statusText.textContent = text;
  arcCore.classList.toggle("active", active);
}

function speakReply(text) {
  if (!voiceEnabled) return;
  const cleanText = text.replace(/[*#_`]/g, "");
  if (window.Android && window.Android.speak) {
    window.Android.speak(cleanText);
  } else if ("speechSynthesis" in window) {
    window.speechSynthesis.cancel();
    const utter = new SpeechSynthesisUtterance(cleanText);
    utter.lang = "en-IN";
    window.speechSynthesis.speak(utter);
  }
}

voiceToggle.onclick = () => {
  voiceEnabled = !voiceEnabled;
  localStorage.setItem("syed_voice", voiceEnabled ? "on" : "off");
  voiceToggle.textContent = voiceEnabled ? "🔊 Voice ON" : "🔇 Muted";
  if (!voiceEnabled && window.Android && window.Android.stopSpeaking) {
    window.Android.stopSpeaking();
  }
};
voiceToggle.textContent = voiceEnabled ? "🔊 Voice ON" : "🔇 Muted";

// 100% OFFLINE PHONE CONTROL BRAIN
function handleOfflineCommand(rawText) {
  const cmd = rawText.toLowerCase().trim();

  // Flashlight Control
  if (cmd.includes("torch") || cmd.includes("flashlight") || cmd.includes("light")) {
    if (cmd.includes("on") || cmd.includes("chalu") || cmd.includes("jala")) {
      return window.Android ? window.Android.setTorch(true) : "Flashlight sirf Android app mein kaam karegi Boss.";
    }
    if (cmd.includes("off") || cmd.includes("band") || cmd.includes("bujha")) {
      return window.Android ? window.Android.setTorch(false) : "Flashlight sirf Android app mein kaam karegi Boss.";
    }
  }

  // Battery Check
  if (cmd.includes("battery") || cmd.includes("charge")) {
    if (window.Android && window.Android.getBattery) {
      const pct = window.Android.getBattery();
      return `Boss, abhi phone ki battery ${pct}% hai.`;
    }
  }

  // Time & Date
  if (cmd.includes("time") || cmd.includes("samay") || cmd.includes("baje")) {
    const now = new Date().toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit" });
    return `Boss, abhi ${now} ho rahe hain.`;
  }
  if (cmd.includes("date") || cmd.includes("tarikh") || cmd.includes("aaj ka din")) {
    const today = new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" });
    return `Aaj ${today} hai Boss.`;
  }

  // Open Apps & Settings
  if (cmd.includes("wifi") || cmd.includes("wi-fi")) {
    return window.Android ? window.Android.openSystemAction("wifi") : "Opening WiFi settings.";
  }
  if (cmd.includes("bluetooth")) {
    return window.Android ? window.Android.openSystemAction("bluetooth") : "Opening Bluetooth settings.";
  }
  if (cmd.includes("setting")) {
    return window.Android ? window.Android.openSystemAction("settings") : "Opening Settings.";
  }
  if (cmd.includes("camera")) {
    return window.Android ? window.Android.openSystemAction("camera") : "Opening Camera.";
  }
  if (cmd.includes("whatsapp")) {
    return window.Android ? window.Android.openSystemAction("whatsapp") : "Opening WhatsApp.";
  }
  if (cmd.includes("youtube")) {
    return window.Android ? window.Android.openSystemAction("youtube") : "Opening YouTube.";
  }
  if (cmd.includes("chrome") || cmd.includes("browser")) {
    return window.Android ? window.Android.openSystemAction("chrome") : "Opening Chrome.";
  }
  if (cmd.includes("calculator") || cmd.includes("hisab")) {
    return window.Android ? window.Android.openSystemAction("calculator") : "Opening Calculator.";
  }

  return null; // Agar offline command nahi hai toh Online AI ko bhejega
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
    liveBadge.textContent = navigator.onLine ? "Online ✓" : "Offline Mode";
  }
};

closeKeyModal.onclick = () => { keyModal.style.display = "none"; };
liveBadge.onclick = openKeyPopup;
openKeyBtn.onclick = () => { toggleSidebar(false); openKeyPopup(); };

function createNewSession() {
  const newSession = { id: "task_" + Date.now(), title: "New Mission", msgs: [] };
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
    item.textContent = "⚡ " + s.title;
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
  chatTitle.innerHTML = session.title === "New Mission" ? 'SYED <span>JARVIS</span>' : session.title;
  messages.innerHTML = '<div class="ai-msg">Systems online Boss! Main offline aur online dono modes mein taiyaar hoon. Aap mujhse phone control (Flashlight, WiFi, Apps, Battery) ya koi bhi sawaal pooch sakte hain.</div>';

  session.msgs.forEach(m => {
    const div = document.createElement("

cat > script.js << "EOF"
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
const voiceToggle = document.getElementById("voiceToggle");
const arcCore = document.getElementById("arcCore");
const statusText = document.getElementById("statusText");

let GEMINI_API_KEY = localStorage.getItem("syed_api_key") || "";
let voiceEnabled = localStorage.getItem("syed_voice") !== "off";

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

function updateStatus(text, active = false) {
  statusText.textContent = text;
  arcCore.classList.toggle("active", active);
}

function speakReply(text) {
  if (!voiceEnabled) return;
  const cleanText = text.replace(/[*#_`]/g, "");
  if (window.Android && window.Android.speak) {
    window.Android.speak(cleanText);
  } else if ("speechSynthesis" in window) {
    window.speechSynthesis.cancel();
    const utter = new SpeechSynthesisUtterance(cleanText);
    utter.lang = "en-IN";
    window.speechSynthesis.speak(utter);
  }
}

voiceToggle.onclick = () => {
  voiceEnabled = !voiceEnabled;
  localStorage.setItem("syed_voice", voiceEnabled ? "on" : "off");
  voiceToggle.textContent = voiceEnabled ? "🔊 Voice ON" : "🔇 Muted";
  if (!voiceEnabled && window.Android && window.Android.stopSpeaking) {
    window.Android.stopSpeaking();
  }
};
voiceToggle.textContent = voiceEnabled ? "🔊 Voice ON" : "🔇 Muted";

// 100% OFFLINE PHONE CONTROL BRAIN
function handleOfflineCommand(rawText) {
  const cmd = rawText.toLowerCase().trim();

  // Flashlight Control
  if (cmd.includes("torch") || cmd.includes("flashlight") || cmd.includes("light")) {
    if (cmd.includes("on") || cmd.includes("chalu") || cmd.includes("jala")) {
      return window.Android ? window.Android.setTorch(true) : "Flashlight sirf Android app mein kaam karegi Boss.";
    }
    if (cmd.includes("off") || cmd.includes("band") || cmd.includes("bujha")) {
      return window.Android ? window.Android.setTorch(false) : "Flashlight sirf Android app mein kaam karegi Boss.";
    }
  }

  // Battery Check
  if (cmd.includes("battery") || cmd.includes("charge")) {
    if (window.Android && window.Android.getBattery) {
      const pct = window.Android.getBattery();
      return `Boss, abhi phone ki battery ${pct}% hai.`;
    }
  }

  // Time & Date
  if (cmd.includes("time") || cmd.includes("samay") || cmd.includes("baje")) {
    const now = new Date().toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit" });
    return `Boss, abhi ${now} ho rahe hain.`;
  }
  if (cmd.includes("date") || cmd.includes("tarikh") || cmd.includes("aaj ka din")) {
    const today = new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" });
    return `Aaj ${today} hai Boss.`;
  }

  // Open Apps & Settings
  if (cmd.includes("wifi") || cmd.includes("wi-fi")) {
    return window.Android ? window.Android.openSystemAction("wifi") : "Opening WiFi settings.";
  }
  if (cmd.includes("bluetooth")) {
    return window.Android ? window.Android.openSystemAction("bluetooth") : "Opening Bluetooth settings.";
  }
  if (cmd.includes("setting")) {
    return window.Android ? window.Android.openSystemAction("settings") : "Opening Settings.";
  }
  if (cmd.includes("camera")) {
    return window.Android ? window.Android.openSystemAction("camera") : "Opening Camera.";
  }
  if (cmd.includes("whatsapp")) {
    return window.Android ? window.Android.openSystemAction("whatsapp") : "Opening WhatsApp.";
  }
  if (cmd.includes("youtube")) {
    return window.Android ? window.Android.openSystemAction("youtube") : "Opening YouTube.";
  }
  if (cmd.includes("chrome") || cmd.includes("browser")) {
    return window.Android ? window.Android.openSystemAction("chrome") : "Opening Chrome.";
  }
  if (cmd.includes("calculator") || cmd.includes("hisab")) {
    return window.Android ? window.Android.openSystemAction("calculator") : "Opening Calculator.";
  }

  return null; // Agar offline command nahi hai toh Online AI ko bhejega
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
    liveBadge.textContent = navigator.onLine ? "Online ✓" : "Offline Mode";
  }
};

closeKeyModal.onclick = () => { keyModal.style.display = "none"; };
liveBadge.onclick = openKeyPopup;
openKeyBtn.onclick = () => { toggleSidebar(false); openKeyPopup(); };

function createNewSession() {
  const newSession = { id: "task_" + Date.now(), title: "New Mission", msgs: [] };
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
    item.textContent = "⚡ " + s.title;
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
  chatTitle.innerHTML = session.title === "New Mission" ? 'SYED <span>JARVIS</span>' : session.title;
  messages.innerHTML = '<div class="ai-msg">Systems online Boss! Main offline aur online dono modes mein taiyaar hoon. Aap mujhse phone control (Flashlight, WiFi, Apps, Battery) ya koi bhi sawaal pooch sakte hain.</div>';

  session.msgs.forEach(m => {
    const div = document.createElement("div");
    div.className = m.role === "user" ? "user" : "ai-msg";
    div.textContent = m.text;
    messages.appendChild(div);
  });
  messages.scrollTop = messages.scrollHeight;
  liveBadge.textContent = navigator.onLine ? (GEMINI_API_KEY ? "Online ✓" : "🔑 Set Key") : "Offline Mode";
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
            parts: [{ text: "You are J.A.R.V.I.S. (SYED AI), an intelligent, calm, futuristic personal AI assistant. Address the user as Boss naturally, keep answers crisp and practical in Hindi, Hinglish, or English matching the user's language." }]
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

  // 1. Pehle check karega ki kya yeh OFFLINE phone control command hai
  const offlineReply = handleOfflineCommand(text);
  if (offlineReply) {
    updateStatus("OFFLINE COMMAND EXECUTED", true);
    session.msgs.push({ role: "ai", text: offlineReply });
    saveSessions();
    renderChat();
    speakReply(offlineReply);
    setTimeout(() => updateStatus("SYSTEM READY • BOSS", false), 2000);
    return;
  }

  // 2. Agar internet band hai toh offline message dega
  if (!navigator.onLine) {
    const msg = "Boss, abhi internet band hai. Offline mein aap mujhse Flashlight, Battery, Time, WiFi, Bluetooth, Camera, WhatsApp, ya YouTube control kar sakte hain.";
    session.msgs.push({ role: "ai", text: msg });
    saveSessions();
    renderChat();
    speakReply(msg);
    return;
  }

  // 3. Online AI (Gemini)
  if (!GEMINI_API_KEY) {
    openKeyPopup();
    return;
  }

  updateStatus("PROCESSING NEURAL QUERY...", true);
  const typing = document.createElement("div");
  typing.className = "ai-msg";
  typing.textContent = "Analyzing...";
  messages.appendChild(typing);
  messages.scrollTop = messages.scrollHeight;

  try {
    const historyPayload = session.msgs.slice(-10).map(m => ({
      role: m.role === "user" ? "user" : "model",
      parts: [{ text: m.text }]
    }));

    const reply = await askWithFallback(historyPayload);
    session.msgs.push({ role: "ai", text: reply });
    speakReply(reply);
  } catch (err) {
    session.msgs.push({ role: "ai", text: "Boss, error aaya: " + err.message });
  }

  updateStatus("SYSTEM ONLINE • READY BOSS", false);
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
    updateStatus("LISTENING TO BOSS...", true);
    input.placeholder = "Listening...";
    window.Android.startVoice();
    return;
  }
};

function onVoiceResult(text) {
  input.value = text;
  micBtn.classList.remove("listening");
  input.placeholder = "Command or ask Boss...";
  sendMessage(); // Bolte hi automatic execute/send ho jayega!
}

function onVoiceError() {
  micBtn.classList.remove("listening");
  updateStatus("SYSTEM READY • BOSS", false);
  input.placeholder = "Command or ask Boss...";
}

sendBtn.onclick = sendMessage;
input.addEventListener("keypress", (e) => { if (e.key === "Enter") sendMessage(); });

renderSidebar();
renderChat();
