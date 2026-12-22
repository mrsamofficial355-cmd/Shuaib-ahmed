
  // --- Pin-to-Pin Android JSON Action Executor ---
  
  // --- Multi-Step LLM JSON Action Router ---
  const ACTION_ROUTER_PROMPT = `You are SYED's Android Phone Control Router.
When the user gives a phone control command (open app, lock, scroll, back, home, notifications, quick_settings, screenshot, click a button, type text, send latest gallery photo on WhatsApp, read screen), respond ONLY with valid JSON (no markdown, no extra text):
{
  "reply": "short Hinglish confirmation for the Boss",
  "actions": [
    { "action": "play_youtube|open_app|lock|home|back|recents|notifications|quick_settings|screenshot|click_text|type|scroll|tap_xy|send_photo|read_screen", "target": "", "text": "", "direction": "down", "delay": 700 }
  ]
}
Rules:
- To play or search a song/video on YouTube, use ONE step: { "action": "play_youtube", "target": "youtube", "text": "<song or artist query>", "delay": 500 }.
- Use "delay" (ms) between steps (e.g. 1200 after open_app, 500 after click_text/type).
- If the user is asking a normal knowledge/chat question (NOT phone control), return:
  { "reply": "your helpful Hinglish answer here", "actions": [] }
- Always output strictly valid JSON.`;

  async function executeActionSequence(actions) {
    if (!Array.isArray(actions) || actions.length === 0) return [];
    const results = [];
    for (const step of actions) {
      const waitMs = typeof step.delay === "number" ? step.delay : 600;
      const res = runPhoneAction(step);
      results.push({ step: step.action, result: res });
      if (res === "ERR:ACCESSIBILITY_OFF") {
        break;
      }
      await new Promise((r) => setTimeout(r, waitMs));
    }
    return results;
  }

  function parseRouterJson(raw) {
    if (!raw || typeof raw !== "string") return null;
    const cleaned = raw.replace(/^```(?:json)?\s*/i, "").replace(/\s*```$/i, "").trim();
    const match = cleaned.match(/\{[\s\S]*\}/);
    if (!match) return null;
    try {
      const obj = JSON.parse(match[0]);
      if (typeof obj === "object" && obj !== null) return obj;
    } catch (e) {}
    return null;
  }

  async function routeCommandWithLLM(userText) {
    const groqKey = localStorage.getItem("syed_groq_key") || localStorage.getItem("groq_api_key") || "";
    const geminiKey = localStorage.getItem("syed_gemini_key") || localStorage.getItem("gemini_api_key") || "";

    const isLikelyAction = /(open|khol|lock|scroll|click|tap|press|type|likh|bhej|send|photo|whatsapp|youtube|back|peeche|home|screenshot|notification|settings|swipe|play|search|band|close)/i.test(userText);
    if (!isLikelyAction) return null;
    if (!groqKey && !geminiKey) return null;

    let screenContext = "";
    if (window.Android && typeof window.Android.executeActionJson === "function") {
      try {
        const s = window.Android.executeActionJson(JSON.stringify({ action: "read_screen" }));
        if (s && !s.startsWith("ERR:")) screenContext = "\nCurrent screen text: " + s.slice(0, 600);
      } catch (e) {}
    }

    const fullUserPrompt = userText + screenContext;
    let rawReply = "";

    try {
      if (groqKey) {
        const resp = await fetch("https://api.groq.com/openai/v1/chat/completions", {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "Authorization": "Bearer " + groqKey.trim()
          },
          body: JSON.stringify({
            model: "openai/gpt-oss-120b",
            temperature: 0.1,
            messages: [
              { role: "system", content: ACTION_ROUTER_PROMPT },
              { role: "user", content: fullUserPrompt }
            ]
          })
        });
        if (resp.ok) {
          const data = await resp.json();
          rawReply = data?.choices?.[0]?.message?.content || "";
        }
      } else if (geminiKey) {
        const resp = await fetch(
          "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=" + encodeURIComponent(geminiKey.trim()),
          {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              systemInstruction: { parts: [{ text: ACTION_ROUTER_PROMPT }] },
              contents: [{ role: "user", parts: [{ text: fullUserPrompt }] }],
              generationConfig: { temperature: 0.1 }
            })
          }
        );
        if (resp.ok) {
          const data = await resp.json();
          rawReply = data?.candidates?.[0]?.content?.parts?.[0]?.text || "";
        }
      }
    } catch (e) {
      return null;
    }

    const parsed = parseRouterJson(rawReply);
    if (!parsed) return null;

    if (Array.isArray(parsed.actions) && parsed.actions.length > 0) {
      const execResults = await executeActionSequence(parsed.actions);
      const blocked = execResults.some((x) => x.result === "ERR:ACCESSIBILITY_OFF");
      if (blocked) {
        return "Boss, phone ki Settings > Accessibility > SYED on kar dein, phir yeh action chalega.";
      }
    }
    return parsed.reply || null;
  }

  function runPhoneAction(actionObj) {
    if (window.Android && typeof window.Android.executeActionJson === "function") {
      return window.Android.executeActionJson(JSON.stringify(actionObj));
    }
    return "ERR:NO_BRIDGE";
  }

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
  const groqKeyInput = document.getElementById("groqKeyInput");
  const apiKeyInput = document.getElementById("apiKeyInput");
  const saveKeyBtn = document.getElementById("saveKeyBtn");
  const closeKeyModal = document.getElementById("closeKeyModal");
  const liveBadge = document.getElementById("liveBadge");
  const openKeyBtn = document.getElementById("openKeyBtn");
  const voiceToggle = document.getElementById("voiceToggle");
  const wakeToggle = document.getElementById("wakeToggle");
  const arcCore = document.getElementById("arcCore");
  const statusText = document.getElementById("statusText");

  let GROQ_API_KEY = localStorage.getItem("syed_groq_key") || "";
  let GEMINI_API_KEY = localStorage.getItem("syed_api_key") || "";
  let brainMemory = JSON.parse(localStorage.getItem("syed_brain_memory") || "[]");
  let voiceEnabled = localStorage.getItem("syed_voice") !== "off";
  let wakeEnabled = false;
  let awaitingWakeCommand = false;
  let isSpeaking = false;
  let lastAnswerSource = "⚡ Groq";

  const OMNI_SYSTEM_PROMPT = `You are SYED, an all-knowing, ultra-intelligent personal super-brain.
You have deep, authoritative mastery across EVERY domain:
1. Geopolitics, world history, international relations, and global economy.
2. Stock market, finance, investments, trading concepts, and business strategy.
3. Indian & International Law (constitution, BNS/IPC, motor vehicle rules, banking/loans, contracts).
4. World Geography, countries, capitals, Indian states/UTs, Prime Ministers, exact distances (e.g., Bengaluru to USA ~13,300–14,000 km), and navigation.
5. Space, astrophysics, astronomy, cosmos, planets, black holes, and science.
6. Every human language (Hindi, Hinglish, Urdu, English, Kannada, Arabic, Turkish, etc.) — always reply in the exact language/script style the user uses.

Rules:
- Address the user naturally as "Boss".
- Talk like a warm, intelligent, loyal friend and assistant. Handle both casual everyday chats naturally in Hinglish/Hindi/English AND deep expert queries with real facts.
- Current Date & Time: ${new Date().toLocaleString("en-IN")}.
- User's Permanent Memory Facts: ${brainMemory.length ? brainMemory.join(" | ") : "User is Boss (Syed Shoaib Ahmed) based in Bengaluru, India."}`;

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
    const cleanText = text.replace(/[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}*#_`]/gu, "").replace(/\s+/g, " ").trim();
    isSpeaking = true;
    if (window.Android && window.Android.pauseMicForSpeech) {
      window.Android.pauseMicForSpeech(true);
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

    const waitMs = Math.min(Math.max(cleanText.length * 55, 1200), 6000);
    setTimeout(() => {
      isSpeaking = false;
      if (window.Android && window.Android.pauseMicForSpeech) {
        window.Android.pauseMicForSpeech(false);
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

  const bgToggle = document.getElementById("bgToggle");
  let bgEnabled = false;
  if (bgToggle) {
    bgToggle.addEventListener("click", () => {
      bgEnabled = !bgEnabled;
      bgToggle.style.background = bgEnabled ? "#00e5ff" : "rgba(0,229,255,0.12)";
      bgToggle.style.color = bgEnabled ? "#000" : "#00e5ff";
      bgToggle.textContent = bgEnabled ? "🌐 ON" : "🌐 BG";
      if (bgEnabled && isManualMicListening) {
        isManualMicListening = false;
        micBtn.classList.remove("listening");
        micBtn.style.background = "";
        micBtn.style.color = "";
      }
      if (bgEnabled && wakeEnabled) {
        wakeEnabled = false;
        if (wakeToggle) wakeToggle.style.background = "rgba(0,229,255,0.12)";
        if (wakeToggle) wakeToggle.style.color = "#00e5ff";
        if (wakeToggle) wakeToggle.textContent = "👂 Wake";
        if (window.Android && window.Android.setWakeWordMode) window.Android.setWakeWordMode(false);
      }
      if (window.Android && window.Android.toggleBackgroundMode) {
        const msg = window.Android.toggleBackgroundMode(bgEnabled);
        updateStatus(bgEnabled ? "GLOBAL BACKGROUND ACTIVE" : "OMNI-BRAIN READY • BOSS", bgEnabled);
        speakReply(msg);
      }
    });
  }

  if (wakeToggle) wakeToggle.addEventListener("click", () => {
    wakeEnabled = !wakeEnabled;
    if (wakeToggle) wakeToggle.style.background = wakeEnabled ? "#00e5ff" : "rgba(0,229,255,0.12)";
    if (wakeToggle) wakeToggle.style.color = wakeEnabled ? "#000" : "#00e5ff";
    if (wakeToggle) wakeToggle.textContent = wakeEnabled ? "👂 ON" : "👂 Wake";
    updateStatus(wakeEnabled ? "WAKE WORD ACTIVE ('HEY SYED')" : "OMNI-BRAIN ONLINE • READY BOSS", wakeEnabled);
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

    if (!cmd || /^(hi|hii|hello|hey|salam|assalamualaikum|namaste)$/.test(cmd)) {
      return "Walaikum Assalam Boss! Bataiye, aaj kya plan hai?";
    }
    if (cmd.includes("kya haal") || cmd.includes("kaise ho") || cmd.includes("how are you") || cmd.includes("kaisa hai")) {
      return "Ekdam first class Boss! Mere saare systems 100% active hain. Aap sunaiye, din kaisa ja raha hai?";
    }
    if (cmd.includes("kya kar rahe") || cmd.includes("kya kar raha") || cmd.includes("what are you doing")) {
      return "Bas aapke agle mission aur commands ka intezar kar raha hoon Boss. Bataiye kya karna hai?";
    }
    if (cmd.includes("kaun ho") || cmd.includes("who are you") || cmd.includes("tumhara naam")) {
      return "Main SYED hoon Boss — aapka apna personal assistant, hamesha aapki service mein.";
    }
    if (cmd.includes("thank") || cmd.includes("shukriya") || cmd.includes("dhanyavad")) {
      return "Always ready for you Boss! Aur koi kaam ho toh bas boliye.";
    }
    if (cmd.includes("bore") || cmd.includes("thak gaya") || cmd.includes("mood off")) {
      return "Koi baat nahi Boss, thoda break le lijiye. Chahein toh koi gaana bajau ya kisi interesting topic par baat karein?";
    }
    if (cmd.includes("good morning") || cmd.includes("subah bakhair")) {
      return "Good morning Boss! Aaj ka din zabardast rahega. Bataiye pehla task kya hai?";
    }
    if (cmd.includes("good night") || cmd.includes("shabba khair")) {
      return "Good night Boss! Aaram kijiye, main background mein alerts aur alarms par nazar rakhunga.";
    }

    // Permanent Memory Save: "yaad rakho ..." or "remember ..."
    if (cmd.startsWith("yaad rakho ") || cmd.startsWith("remember ")) {
      const fact = rawText.replace(/^(hey\s+syed\s+)?(yaad\s+rakho|remember)\s+/i, "").trim();
      if (fact) {
        brainMemory.push(fact);
        localStorage.setItem("syed_brain_memory", JSON.stringify(brainMemory));
        return `Done Boss! Maine apni permanent memory mein save kar liya hai: "${fact}"`;
      }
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

    // 3. Alarm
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
      return "Boss, kitne minute ka timer lagana hai?";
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
    if (cmd === "time" || cmd.includes("time kya") || cmd.includes("kitne baje")) {
      const now = new Date().toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit" });
      return `Boss, abhi ${now} ho rahe hain.`;
    }
    if (cmd === "date" || cmd.includes("aaj ki tarikh") || cmd.includes("aaj ka din")) {
      const today = new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" });
      return `Aaj ${today} hai Boss.`;
    }

    // 9. System Settings & Installed Apps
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

    const isMultiStep = /\b(and|aur|play|search|bhej|send|msg|message|type|click|scroll|call|chalao|bajao)\b/i.test(cmd);
    if (!isMultiStep && (cmd.startsWith("open ") || cmd.endsWith(" kholo") || cmd.endsWith(" open"))) {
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
    groqKeyInput.value = GROQ_API_KEY;
    apiKeyInput.value = GEMINI_API_KEY;
    keyModal.style.display = "flex";
  }

  saveKeyBtn.addEventListener("click", () => {
    GROQ_API_KEY = groqKeyInput.value.trim();
    GEMINI_API_KEY = apiKeyInput.value.trim();
    localStorage.setItem("syed_groq_key", GROQ_API_KEY);
    localStorage.setItem("syed_api_key", GEMINI_API_KEY);
    keyModal.style.display = "none";
    updateBadge();
  });

  function updateBadge() {
    if (GROQ_API_KEY) liveBadge.textContent = "⚡ Groq ✓";
    else if (GEMINI_API_KEY) liveBadge.textContent = "Live ✓";
    else liveBadge.textContent = "🧠 Brain";
  }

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
    messages.innerHTML = '<div class="ai-msg">Omni-Brain online Boss! Geopolitics, Stock Market, Law, Space, World Geography, Languages, ya Phone Control—jo poochna hai poochiye.</div>';

    session.msgs.forEach(m => {
      const div = document.createElement("div");
      div.className = m.role === "user" ? "user" : "ai-msg";
      div.textContent = m.text;
      if (m.role !== "user" && m.source) {
        const sTag = document.createElement("div");
        sTag.style.cssText = "font-size:10px;color:#64748b;margin-top:6px;text-align:right;letter-spacing:0.3px;";
        sTag.textContent = "Source: " + m.source;
        div.appendChild(sTag);
      }
      messages.appendChild(div);
    });
    messages.scrollTop = messages.scrollHeight;
    updateBadge();
  }

  // BRAIN 1: Groq Ultra-Fast Engine (Parallel Ready)
  async function askGroqBrain(historyMsgs, customPrompt) {
    const cleanKey = (GROQ_API_KEY || "").trim().replace(/^["']|["']$/g, "");
    if (!cleanKey) throw new Error("Groq API key missing");

    const msgs = [{ role: "system", content: customPrompt || OMNI_SYSTEM_PROMPT }].concat(
      historyMsgs.slice(-4).map(m => ({
        role: m.role === "user" ? "user" : "assistant",
        content: m.text
      }))
    );

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 4500);
    try {
      const res = await fetch("https://api.groq.com/openai/v1/chat/completions", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "Authorization": "Bearer " + cleanKey
        },
        body: JSON.stringify({
          model: "openai/gpt-oss-120b",
          messages: msgs,
          temperature: 0.5,
          max_tokens: 240
        }),
        signal: controller.signal
      });
      clearTimeout(timer);
      const data = await res.json();
      if (data?.choices?.[0]?.message?.content) {
        return data.choices[0].message.content.trim();
      }
      throw new Error(data?.error?.message || "Groq busy");
    } catch (e) {
      clearTimeout(timer);
      throw e;
    }
  }

  // BRAIN 2: Gemini Flash Engine (Parallel Ready)
  async function askGeminiBrain(historyMsgs) {
    const cleanKey = (GEMINI_API_KEY || "").trim().replace(/^["']|["']$/g, "");
    if (!cleanKey) throw new Error("Gemini API key missing");

    const contents = historyMsgs.slice(-4).map(m => ({
      role: m.role === "user" ? "user" : "model",
      parts: [{ text: m.text }]
    }));

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 4500);
    try {
      const res = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=${encodeURIComponent(cleanKey)}`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            systemInstruction: { parts: [{ text: OMNI_SYSTEM_PROMPT }] },
            contents: contents,
            generationConfig: { temperature: 0.5, maxOutputTokens: 240 }
          }),
          signal: controller.signal
        }
      );
      clearTimeout(timer);
      const data = await res.json();
      const reply = data?.candidates?.[0]?.content?.parts?.[0]?.text;
      if (reply) return reply.trim();
      throw new Error(data?.error?.message || "Gemini busy");
    } catch (e) {
      clearTimeout(timer);
      throw e;
    }
  }

  // DUAL-BRAIN FUSION: Groq + Gemini dono se ek saath lekar best answer banayega
  async function askOmniBrain(historyMsgs, latestText) {
    if (/(kisne banaya|who made you|who is make you|who created you|tera malik|tumhara malik|creator|developer)/i.test(latestText || "")) {
      lastAnswerSource = "🧠 SYED Core";
      return "Mujhe mere Boss Syed Shoaib Ahmed ne design aur develop kiya hai. Main aapka personal assistant SYED hoon!";
    }
    const hasGroq = !!(GROQ_API_KEY || "").trim();
    const hasGemini = !!(GEMINI_API_KEY || "").trim();
    let errors = [];

    if (hasGroq && hasGemini) {
      const [groqRes, geminiRes] = await Promise.allSettled([
        askGroqBrain(historyMsgs),
        askGeminiBrain(historyMsgs)
      ]);
      const gText = groqRes.status === "fulfilled" ? groqRes.value : "";
      const gemText = geminiRes.status === "fulfilled" ? geminiRes.value : "";

      if (gText && gemText) {
        lastAnswerSource = "⚡ Groq + ✨ Gemini";
        try {
          const fusionMsgs = [{
            role: "user",
            content: `Question: "${latestText}"

Answer 1: ${gText}

Answer 2: ${gemText}

Combine the best, most accurate facts from both into ONE short, natural answer (do not mention Answer 1 or Answer 2).`
          }];
          return await askGroqBrain(fusionMsgs);
        } catch (e) {
          lastAnswerSource = "✨ Gemini";
          return gemText;
        }
      }
      if (gText) { lastAnswerSource = "⚡ Groq"; return gText; }
      if (gemText) { lastAnswerSource = "✨ Gemini"; return gemText; }
      if (groqRes.reason) errors.push("Groq: " + groqRes.reason.message);
      if (geminiRes.reason) errors.push("Gemini: " + geminiRes.reason.message);
    } else if (hasGroq) {
      try {
        const res = await askGroqBrain(historyMsgs);
        lastAnswerSource = "⚡ Groq";
        return res;
      } catch (e) {
        errors.push("Groq: " + e.message);
      }
    } else if (hasGemini) {
      try {
        const res = await askGeminiBrain(historyMsgs);
        lastAnswerSource = "✨ Gemini";
        return res;
      } catch (e) {
        errors.push("Gemini: " + e.message);
      }
    }

    lastAnswerSource = "⚠️ System";
    if (errors.length > 0) {
      return "Boss, API error aa raha hai (" + errors.join(" | ") + "). Upar '⚡ Groq ✓' par tap karke valid API key check karein!";
    }
    return "Boss, intelligent answers ke liye upar '⚡ Groq ✓' par tap karke apni Groq ya Gemini API key lagayein!";
  }

  // BRAIN 3: Free Zero-Key Live Knowledge Search (Wikipedia Summary API)
  async function askFreeKnowledgeEngine(query) {
    const cleanQ = query.replace(/[?!.]/g, "").trim();
    const searchUrl = `https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${encodeURIComponent(cleanQ)}&format=json&origin=*`;
    const sRes = await fetch(searchUrl);
    const sData = await sRes.json();
    if (sData?.query?.search?.length > 0) {
      const topTitle = sData.query.search[0].title;
      const sumRes = await fetch(`https://en.wikipedia.org/api/rest_v1/page/summary/${encodeURIComponent(topTitle)}`);
      const sumData = await sumRes.json();
      if (sumData?.extract) {
        return `Boss (${topTitle}): ${sumData.extract}`;
      }
    }
    throw new Error("No info found");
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
      setTimeout(() => updateStatus(wakeEnabled ? "WAKE WORD ACTIVE ('HEY SYED')" : "OMNI-BRAIN READY • BOSS", wakeEnabled), 2000);
      return;
    }

    if (typeof routeCommandWithLLM === "function") {
      const routedReply = await routeCommandWithLLM(text).catch(() => null);
      if (routedReply) {
        updateStatus("ACTION ROUTED", true);
        session.msgs.push({ role: "ai", text: routedReply, source: "Action Router" });
        saveSessions();
        renderChat();
        speakReply(routedReply);
        setTimeout(() => updateStatus(wakeEnabled ? "WAKE WORD ACTIVE ('HEY SYED')" : "OMNI-BRAIN READY • BOSS", wakeEnabled), 2000);
        return;
      }
    }

    if (!navigator.onLine) {
      const msg = "Boss, internet band hai. Offline mein Call, SMS, Alarm, Timer, Volume, Flashlight, Battery, Memory, aur Apps sab chalenge.";
      session.msgs.push({ role: "ai", text: msg });
      saveSessions();
      renderChat();
      speakReply(msg);
      return;
    }

    updateStatus("OMNI-BRAIN THINKING...", true);
    const typing = document.createElement("div");
    typing.className = "ai-msg";
    typing.textContent = "Analyzing across global knowledge base...";
    messages.appendChild(typing);
    messages.scrollTop = messages.scrollHeight;

    try {
      const reply = await askOmniBrain(session.msgs, text);
      session.msgs.push({ role: "ai", text: reply, source: typeof lastAnswerSource !== "undefined" ? lastAnswerSource : "" });
      speakReply(reply);
    } catch (err) {
      session.msgs.push({ role: "ai", text: "Boss, is sawal ke deep analysis ke liye upar '🧠 Brain' par tap karke apni free Groq API Key (gsk_...) laga dein!" });
    }

    updateStatus(wakeEnabled ? "WAKE WORD ACTIVE ('HEY SYED')" : "OMNI-BRAIN ONLINE • READY BOSS", wakeEnabled);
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

  let isManualMicListening = false;

  micBtn.addEventListener("click", () => {
    if (!window.Android || typeof window.Android.startVoice !== "function") return;
    isManualMicListening = !isManualMicListening;
    if (isManualMicListening) {
      input.value = "";
      micBtn.classList.add("listening");
      micBtn.style.background = "#00e5ff";
      micBtn.style.color = "#000";
      updateStatus("MIC CONTINUOUS ON • BOLIYE BOSS", true);
      input.placeholder = "Continuous listening ON...";
      window.Android.startVoice();
    } else {
      micBtn.classList.remove("listening");
      micBtn.style.background = "";
      micBtn.style.color = "";
      updateStatus(wakeEnabled ? "WAKE WORD ACTIVE ('HEY SYED')" : "OMNI-BRAIN READY • BOSS", wakeEnabled);
      input.placeholder = "Ask anything or give command Boss...";
      if (window.Android.stopVoice) window.Android.stopVoice();
    }
  });

  window.onVoiceReady = function() {
    if (isManualMicListening) {
      micBtn.classList.add("listening");
      input.placeholder = "Sun raha hoon Boss (ON)...";
    }
  };

  window.onVoicePartial = function(partialText) {
    if (isManualMicListening) {
      input.value = partialText;
    }
  };

  window.onVoiceResult = function(text) {
    input.value = text;
    // Mic ko OFF nahi karenge — sirf message bhej kar mic ko ON hi rakhenge!
    setTimeout(() => {
      sendMessage();
      if (isManualMicListening) {
        input.placeholder = "Continuous listening ON...";
      }
    }, 200);
  };

  window.onVoiceError = function() {
    if (!isManualMicListening) {
      micBtn.classList.remove("listening");
      input.placeholder = "Ask anything or give command Boss...";
    }
  };

  sendBtn.addEventListener("click", sendMessage);
  input.addEventListener("keypress", (e) => { if (e.key === "Enter") sendMessage(); });

  renderSidebar();
  renderChat();
});
