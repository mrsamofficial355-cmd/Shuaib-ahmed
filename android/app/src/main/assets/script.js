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

let sessions = JSON.parse(localStorage.getItem("syed_sessions")) || [];
let currentId = localStorage.getItem("syed_current_id") || null;

if (!currentId || !sessions.find(s => s.id === currentId)) {
  createNewSession();
}

function createNewSession() {
  const newSession = {
    id: "task_" + Date.now(),
    title: "New Task",
    msgs: []
  };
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
  messages.innerHTML = '<div class="ai-msg">Hello! How can I help you with your tasks or projects today?</div>';

  session.msgs.forEach(m => {
    const div = document.createElement("div");
    div.className = m.role === "user" ? "user" : "ai-msg";
    div.textContent = m.text;
    messages.appendChild(div);
  });
  messages.scrollTop = messages.scrollHeight;
}

function sendMessage() {
  const text = input.value.trim();
  if (!text) return;

  const session = getCurrentSession();
  if (session.msgs.length === 0) {
    session.title = text.slice(0, 26) + (text.length > 26 ? "..." : "");
  }

  session.msgs.push({ role: "user", text: text });
  session.msgs.push({ role: "ai", text: "SYED AI: " + text });

  saveSessions();
  input.value = "";
  renderChat();
  renderSidebar();
}

function toggleSidebar(open) {
  sidebar.classList.toggle("open", open);
  overlay.classList.toggle("show", open);
}

menuBtn.onclick = () => toggleSidebar(true);
closeSidebar.onclick = () => toggleSidebar(false);
overlay.onclick = () => toggleSidebar(false);

newChatBtn.onclick = () => {
  createNewSession();
  toggleSidebar(false);
};

clearAllBtn.onclick = () => {
  if (confirm("Delete all tasks & project history?")) {
    sessions = [];
    createNewSession();
    toggleSidebar(false);
  }
};

// Voice Mic (Android Bridge + Web Speech fallback)
micBtn.onclick = () => {
  if (window.Android && window.Android.startVoice) {
    micBtn.classList.add("listening");
    input.placeholder = "Listening...";
    window.Android.startVoice();
    return;
  }
  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (SpeechRecognition) {
    const recognition = new SpeechRecognition();
    recognition.lang = "en-IN";
    recognition.start();
    micBtn.classList.add("listening");
    input.placeholder = "Listening...";
    recognition.onresult = (e) => {
      input.value = e.results[0][0].transcript;
      micBtn.classList.remove("listening");
      input.placeholder = "Message SYED...";
    };
    recognition.onerror = recognition.onend = () => {
      micBtn.classList.remove("listening");
      input.placeholder = "Message SYED...";
    };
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
