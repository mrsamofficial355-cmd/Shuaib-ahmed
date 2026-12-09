const input = document.getElementById("message");
const messages = document.getElementById("messages");
const sendBtn = document.getElementById("send");
const clearBtn = document.getElementById("clear");

let history = JSON.parse(localStorage.getItem("syed_history") || "[]");

history = history.map(item =>
  typeof item === "string" ? {role: "user", text: item} : item
);

function saveHistory() {
  localStorage.setItem("syed_history", JSON.stringify(history));
}

function showHistory() {
  messages.innerHTML = "";

  if (history.length === 0) {
    const welcome = document.createElement("div");
    welcome.className = "ai-msg";
    welcome.textContent = "Hello! How can I help you today?";
    messages.appendChild(welcome);
  }

  history.forEach(item => {
    const div = document.createElement("div");
    div.className = item.role === "user" ? "user" : "ai-msg";
    div.textContent = item.text;
    messages.appendChild(div);
  });

  messages.scrollTop = messages.scrollHeight;
}

async function sendMessage() {
  const text = input.value.trim();
  if (!text || sendBtn.disabled) return;

  history.push({role: "user", text});
  saveHistory();
  showHistory();
  input.value = "";

  sendBtn.disabled = true;

  const thinking = document.createElement("div");
  thinking.className = "ai-msg";
  thinking.textContent = "SAM is thinking...";
  messages.appendChild(thinking);

  try {
    const response = await fetch("/ask", {
      method: "POST",
      headers: {"Content-Type": "application/json"},
      body: JSON.stringify({message: text})
    });

    const data = await response.json();

    if (!response.ok) {
      throw new Error(data.error || "Request failed");
    }

    history.push({role: "assistant", text: data.answer});
    saveHistory();
    showHistory();

  } catch (error) {
    thinking.textContent = "Error: " + error.message;
  } finally {
    sendBtn.disabled = false;
    input.focus();
  }
}

sendBtn.onclick = sendMessage;

input.addEventListener("keydown", event => {
  if (event.key === "Enter") sendMessage();
});

clearBtn.onclick = function() {
  if (confirm("Clear all chat history?")) {
    history = [];
    localStorage.removeItem("syed_history");
    showHistory();
  }
};

showHistory();
