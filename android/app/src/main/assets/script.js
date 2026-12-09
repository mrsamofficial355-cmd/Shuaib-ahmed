document.addEventListener("DOMContentLoaded", () => {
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
  const wakeToggle = document.getElementById("wakeToggle");
  const arcCore = document.getElementById("arcCore");
  const statusText = document.getElementById("statusText");

  let GEMINI_API_KEY = localStorage.getItem("syed_api_key") || "";
  let voiceEnabled = localStorage.getItem("syed_voice") !== "off";
  let wakeEnabled = false;
  let awaitingWakeCommand = false;
  let isSpeaking = false;

  const PREFERRED_MODELS = [
    "gemini-3.8-flash",
    "gemini-2.5-flash",
    "gemini-2.5-flash-lite",
    "gemini-3-flash"
  ];

  let sessions = JSON.parse(localStorage.getItem("syed_sessions")) || [];
  let currentId = localStorage.getItem("syed_current_id") || null;

  if (!currentId || !sessions.find(s => s.id === currentId)) {
    createNewSession();
  }

  function updateStatus(text, active = false) {
    if (statusText) statusText.textContent = text;
    if (arcCore) arcCore.classList.toggle("active", active);
  }

  function speakReply(text) {
    if (!voiceEnabled) return;
    const cleanText = text.replace(/[*#_`]/g, "");
    isSpeaking = true;
    if (wakeEnabled && window.Android && window.Android.setWakeWordMode) {
      window.Android.setWakeWordMode(false);
    }
    try {
      if (window.Android && typeof window.Android.speak === "function") {
        window.Android.speak(cleanText);
      } else if ("speechSynthesis" in window) {
        window.speechSynthesis.cancel();
        const utter = new SpeechSynthesisUtterance(cleanText);
        utter.lang = "en-IN";
        window.speechSynthesis.speak(utter);
      }
    } catch (e) {}

    const waitMs = Math.min(Math.max(cleanText.length * 60, 1200), 5000);
    setTimeout(() => {
      isSpeaking = false;
      if (wakeEnabled && window.Android && window.Android.setWakeWordMode) {
        window.Android.setWakeWordMode(true);
      }
    }, waitMs);
  }

  voiceToggle.addEventListener("click", () => {
    voiceEnabled = !voiceEnabled;
    localStorage.setItem("syed_voice", voiceEnabled ? "on" : "off");
    voiceToggle.textContent = voiceEnabled ? "🔊 ON" : "🔇 OFF";
    if (!voiceEnabled && window.Android && typeof window.Android.stopSpeaking === "function") {
      window.Android.stopSpeaking();
    }
  });
  voiceToggle.textContent = voiceEnabled ? "🔊 ON" : "🔇 OFF";

  wakeToggle.addEventListener("click", () => {
    wakeEnabled = !wakeEnabled;
    wakeToggle.style.background = wakeEnabled ? "#00e5ff" : "rgba(0,229,255,0.12)";
    wakeToggle.style.color = wakeEnabled ? "#000" : "#00e5ff";
    wakeToggle.textContent = wakeEnabled ? "👂 ON" : "👂 Wake";
    updateStatus(wakeEnabled ? "WAKE WORD ACTIVE ('HEY SYED')" : "SYSTEM ONLINE • READY BOSS", wakeEnabled);
    if (window.Android && typeof window.Android.setWakeWordMode === "function") {
      window.Android.setWakeWordMode(wakeEnabled);
    }
  });

  window.onWakeSpeech = function(spokenText) {
    if (isSpeaking) return;
    const lower = spokenText.toLowerCase().trim();
    if (/\b(syed|sayed|said|saied|shoaib)\b/.test(lower)) {
      const stripped = lower.replace(/^(hey|hi|hii|ok|okay|hello|a|eh)?\s*(syed|sayed|said|saied|shoaib)[,\s]*/i, "").trim();
      if (stripped.length > 0) {
        awaitingWakeCommand = false;
        input.value = stripped;
        sendMessage();
      } else {
        awaitingWakeCommand = true;
        updateStatus("YES BOSS? LISTENING...", true);
        speakReply("Ji Boss?");
      }
    } else if (awaitingWakeCommand) {
      awaitingWakeCommand = false;
      input.value = spokenText;
      sendMessage();
    }
  };

  function handleOfflineCommand(rawText) {
    let cmd = rawText.toLowerCase().trim()
      .replace(/^(hey|hi|hii|ok|okay|hello|a|eh)?\s*(syed|sayed|said|saied|shoaib)[,\s]*/i, "")
      .trim();

    if (!cmd || /^(hi|hii|hello|hey|salam|assalamualaikum)$/.test(cmd)) {
      return "Ji Boss! Main ready hoon. Call, SMS, Alarm, Apps ya koi command bolein.";
    }

    // 1. Direct Call
    if (cmd.startsWith("call ") || cmd.includes(" ko call")) {
      let target = cmd.replace(/^call\s+(to\s+)?/, "").replace(/\s+ko\s+call.*$/, "").trim();
      if (target && window.Android && window.Android.makeCall) {
        return window.Android.makeCall(target);
      }
    }

    // 2. Direct SMS
    if (cmd.startsWith("sms ") || cmd.startsWith("send sms ") || cmd.startsWith("message ")) {
      let clean = cmd.replace(/^(send\s+sms\s+to|sms\s+to|sms|message)\s+/, "");
      let parts = clean.split(/\s+(?:message|saying|ki|that)\s+/);
      if (parts.length >= 2 && window.Android && window.Android.sendSms) {
        return window.Android.sendSms(parts[0].trim(), parts.slice(1).join(" ").trim());
      } else {
        const words = clean.split(" ");
        if (words.length >= 2 && window.Android && window.Android.sendSms) {
          return window.Android.sendSms(words[0], words.slice(1).join(" "));
        }
      }
    }

    // 3. Alarm (with or without time)
    if (cmd.includes("alarm")) {
      const normalized = cmd.replace(/p\.m\.?/g, "pm").replace(/a\.m\.?/g, "am");
      const match = normalized.match(/(\d{1,2})[:\s.]?(\d{2})?\s*(am|pm)?/);
      if (match && window.Android && window.Android.setAlarm) {
        let hour = parseInt(match[1], 10);
        let min = match[2] ? parseInt(match[2], 10) : 0;
        const ampm = match[3];
        if ((ampm === "pm" || normalized.includes("shaam") || normalized.includes("raat")) && hour < 12) hour += 12;
        if ((ampm === "am" || normalized.includes("subah")) && hour === 12) hour = 0;
        return window.Android.setAlarm(hour, min, "SYED Alarm");
      }
      return "Boss, kitne baje ka alarm lagana hai? Jaise bolein: 'Set alarm 7:30 PM'.";
    }

    // 4. Timer
    if (cmd.includes("timer")) {
      const match = cmd.match(/(\d+)\s*(minute|min|second|sec)/);
      if (match && window.Android && window.Android.setTimer) {
        let num = parseInt(match[1], 10);
        let secs = match[2].startsWith("min") ? num * 60 : num;
        return window.Android.setTimer(secs, "SYED Timer");
      }
      return "Boss, kitne minute ka timer lagana hai? Jaise bolein: 'Set timer 5 minutes'.";
    }

    // 5. Volume, Brightness & Media
    if (window.Android && window.Android.controlDevice) {
      if (cmd.includes("volume full") || cmd.includes("max volume")) return window.Android.controlDevice("volume_max", "");
      if (cmd.includes("volume up") || cmd.includes("volume badha")) return window.Android.controlDevice("volume_up", "");
      if (cmd.includes("volume down") || cmd.includes("volume kam")) return window.Android.controlDevice("volume_down", "");
      if (cmd.includes("mute")) return window.Android.controlDevice("mute", "");
      if (cmd.includes("brightness full") || cmd.includes("brightness max")) return window.Android.controlDevice("brightness_max", "");
      if (cmd.includes("brightness low") || cmd.includes("brightness kam")) return window.Android.controlDevice("brightness_low", "");
      if (cmd.includes("play music") || cmd.includes("pause music") || cmd.includes("pause song") || cmd.includes("play song")) return window.Android.controlDevice("media_play_pause", "");
      if (cmd.includes("next song") || cmd.includes("next track")) return window.Android.controlDevice("media_next", "");
    }

    // 6. Flashlight
    if (cmd.includes("torch") || cmd.includes("flashlight") || cmd.includes("light")) {
      if (cmd.includes("on") || cmd.includes("chalu") || cmd.includes("jala")) {
        return (window.Android && window.Android.setTorch) ? window.Android.setTorch(true) : "Flashlight on kar di hai Boss.";
      }
      if (cmd.includes("off") || cmd.includes("band") || cmd.includes("bujha")) {
        return (window.Android && window.Android.setTorch) ? window.Android.setTorch(false) : "Flashlight off kar di hai Boss.";
      }
    }

    // 7. Battery
    if (cmd.includes("battery") || cmd.includes("charge")) {
      if (window.Android && window.Android.getBattery) {
        const pct = window.Android.getBattery();
        return `Boss, abhi phone ki battery ${pct}% hai.`;
      }
    }

    // 8. Time & Date
    if (cmd.includes("time") || cmd.includes("samay") || cmd.includes("baje")) {
      const now = new Date().toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit" });
      return `Boss, abhi ${now} ho rahe hain.`;
    }
    if (cmd.includes("date") || cmd.includes("tarikh") || cmd.includes("aaj ka din")) {
      const today = new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" });
      return `Aaj ${today} hai Boss.`;
    }

    // 9. System Settings ("setting" & "settings" dono match honge) & Installed Apps
    if (cmd.includes("setting")) {
      return (window.Android && window.Android.openSystemAction) ? window.Android.openSystemAction("settings") : "Opening settings Boss.";
    }
    const sysActions = ["wifi", "bluetooth", "hotspot", "location", "battery saver", "camera", "calculator"];
    for (const act of sysActions) {
      if (cmd.includes(act)) {
        const key = act.replace(" ", "_");
        return (window.Android && window.Android.openSystemAction) ? window.Android.openSystemAction(key) : `Opening ${act} Boss.`;
      }
    }

    if (cmd.startsWith("open ") || cmd.endsWith(" kholo") || cmd.endsWith(" open")) {
      const appName = cmd.replace(/^open\s+/, "").replace(/\s+(kholo|open)$/, "").trim();
      if (appName && window.Android && window.Android.openSystemAction) {
        let res = window.Android.openSystemAction(appName);
        if (res.includes("nahi mila") && appName.includes(" ")) {
          res = window.Android.openSystemAction(appName.replace(/\s+/g, ""));
        }
        return res;
      }
    }

    return null;
  }

  function openKeyPopup() {
    apiKeyInput.value = GEMINI_API_KEY;
    keyModal.style.display = "flex";
  }

  saveKeyBtn.addEventListener("click", () => {
    const val = apiKeyInput.value.trim();
    if (val) {
      GEMINI_API_KEY = val;
      localStorage.setItem("syed_api_key", GEMINI_API_KEY);
      keyModal.style.display = "none";
      liveBadge.textContent = "Live ✓";
    }
  });

  closeKeyModal.addEventListener("click", () => { keyModal.style.display = "none"; });
  liveBadge.addEventListener("click", openKeyPopup);
  openKeyBtn.addEventListener("click", () => { toggleSidebar(false); openKeyPopup(); });

  function createNewSession() {
    const newSession = { id: "task_" + Date.now(), title: "SYED", msgs: [] };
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
      item.addEventListener("click", () => {
        currentId = s.id;
        saveSessions();
        renderChat();
        renderSidebar();
        toggleSidebar(false);
      });
      historyList.appendChild(item);
    });
  }

  function renderChat() {
    const session = getCurrentSession();
    chatTitle.textContent = session.title === "SYED" ? "SYED" : session.title;
    messages.innerHTML = '<div class="ai-msg">Systems online Boss! Call, SMS, Alarm, Timer, Volume, Brightness, Apps aur "Hey Syed" Wake-Word sab ready hain.</div>';

    session.msgs.forEach(m => {
      const div = document.createElement("div");
      div.className = m.role === "user" ? "user" : "ai-msg";
      div.textContent = m.text;
      messages.appendChild(div);
    });
    messages.scrollTop = messages.scrollHeight;
    liveBadge.textContent = GEMINI_API_KEY ? "Live ✓" : "🔑 Key";
  }

  // Dynamic latest Gemini models list fetch karega taaki kabhi model deprecated error na aaye
  async function getLatestModels() {
    try {
      const res = await fetch(`https://generativelanguage.googleapis.com/v1beta/models?key=${GEMINI_API_KEY}`);
      const data = await res.json();
      if (data.models) {
        const valid = data.models
          .filter(m => m.supportedGenerationMethods && m.supportedGenerationMethods.includes("generateContent"))
          .map(m => m.name.replace("models/", ""))
          .filter(name => name.includes("gemini") && name.includes("flash") && !name.includes("image") && !name.includes("audio"));
        if (valid.length > 0) {
          const ordered = PREFERRED_MODELS.filter(p => valid.includes(p));
          const rest = valid.filter(v => !ordered.includes(v));
          return [...ordered, ...rest];
        }
      }
    } catch (e) {}
    return PREFERRED_MODELS;
  }

  async function askWithFallback(conversationHistory) {
    const models = await getLatestModels();
    let lastError = "Server busy";
    for (const model of models.slice(0, 5)) {
      try {
        const url = `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${GEMINI_API_KEY}`;
        const res = await fetch(url, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            systemInstruction: {
              parts: [{ text: "You are SYED, an intelligent, calm, futuristic personal AI assistant. Address the user as Boss naturally, keep answers crisp and practical in Hindi, Hinglish, or English matching the user's language." }]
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
      session.title = text.slice(0, 24) + (text.length > 24 ? "..." : "");
    }

    session.msgs.push({ role: "user", text: text });
    input.value = "";
    renderChat();
    renderSidebar();

    const offlineReply = handleOfflineCommand(text);
    if (offlineReply) {
      updateStatus("COMMAND EXECUTED", true);
      session.msgs.push({ role: "ai", text: offlineReply });
      saveSessions();
      renderChat();
      speakReply(offlineReply);
      setTimeout(() => updateStatus(wakeEnabled ? "WAKE WORD ACTIVE ('HEY SYED')" : "SYSTEM READY • BOSS", wakeEnabled), 2000);
      return;
    }

    if (!navigator.onLine) {
      const msg = "Boss, internet band hai. Offline mein Call, SMS, Alarm, Timer, Volume, Flashlight, Battery, aur Apps sab chalenge.";
      session.msgs.push({ role: "ai", text: msg });
      saveSessions();
      renderChat();
      speakReply(msg);
      return;
    }

    if (!GEMINI_API_KEY) {
      openKeyPopup();
      return;
    }

    updateStatus("PROCESSING QUERY...", true);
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

    updateStatus(wakeEnabled ? "WAKE WORD ACTIVE ('HEY SYED')" : "SYSTEM ONLINE • READY BOSS", wakeEnabled);
    saveSessions();
    renderChat();
  }

  function toggleSidebar(open) {
    sidebar.classList.toggle("open", open);
    overlay.classList.toggle("show", open);
  }

  menuBtn.addEventListener("click", () => toggleSidebar(true));
  closeSidebar.addEventListener("click", () => toggleSidebar(false));
  overlay.addEventListener("click", () => toggleSidebar(false));

  newChatBtn.addEventListener("click", () => { createNewSession(); toggleSidebar(false); });
  clearAllBtn.addEventListener("click", () => {
    sessions = [];
    createNewSession();
    toggleSidebar(false);
  });

  micBtn.addEventListener("click", () => {
    if (wakeEnabled && window.Android && window.Android.setWakeWordMode) {
      window.Android.setWakeWordMode(false);
    }
    if (window.Android && typeof window.Android.startVoice === "function") {
      micBtn.classList.add("listening");
      updateStatus("LISTENING TO BOSS...", true);
      input.placeholder = "Listening...";
      setTimeout(() => {
        window.Android.startVoice();
      }, 200);
    }
  });

  window.onVoiceResult = function(text) {
    input.value = text;
    micBtn.classList.remove("listening");
    input.placeholder = "Command or ask Boss...";
    sendMessage();
    if (wakeEnabled && window.Android && window.Android.setWakeWordMode) {
      setTimeout(() => window.Android.setWakeWordMode(true), 2000);
    }
  };

  window.onVoiceError = function() {
    micBtn.classList.remove("listening");
    updateStatus(wakeEnabled ? "WAKE WORD ACTIVE ('HEY SYED')" : "SYSTEM READY • BOSS", wakeEnabled);
    input.placeholder = "Command or ask Boss...";
    if (wakeEnabled && window.Android && window.Android.setWakeWordMode) {
      setTimeout(() => window.Android.setWakeWordMode(true), 500);
    }
  };

  sendBtn.addEventListener("click", sendMessage);
  input.addEventListener("keypress", (e) => { if (e.key === "Enter") sendMessage(); });

  renderSidebar();
  renderChat();
});
