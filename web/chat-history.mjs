export const MAX_CHAT_COUNT = 24;
export const MAX_MESSAGES_PER_CHAT = 100;
export const MAX_MESSAGE_CHARS = 10000;
export const MAX_CONVERSATION_CHARS = 40000;

export function makeConversationTitle(value) {
  const text = String(value ?? "").replace(/\s+/gu, " ").trim();
  if (!text) return "New chat";
  return text.length > 46 ? text.slice(0, 43).trimEnd() + "…" : text;
}

export function normalizeChatStore(input) {
  const source = input && typeof input === "object" ? input : {};
  const raw = Array.isArray(source.conversations) ? source.conversations : [];
  const seen = new Set();
  const conversations = raw
    .filter((item) =>
      item &&
      typeof item.id === "string" &&
      item.id.length >= 8 &&
      item.id.length <= 120 &&
      !seen.has(item.id) &&
      seen.add(item.id)
    )
    .map((item) => {
      const createdAt = Number.isFinite(item.createdAt) ? item.createdAt : Date.now();
      const updatedAt = Number.isFinite(item.updatedAt) ? item.updatedAt : createdAt;
      const sourceMessages = (Array.isArray(item.messages) ? item.messages : [])
        .filter((message) =>
          message &&
          (message.role === "user" || message.role === "assistant") &&
          typeof message.text === "string"
        )
        .slice(-MAX_MESSAGES_PER_CHAT);

      // Keep the most recent part of a conversation inside a fixed storage budget.
      let remainingChars = MAX_CONVERSATION_CHARS;
      const messages = [];
      for (const message of [...sourceMessages].reverse()) {
        if (remainingChars <= 0) break;
        const text = message.text.slice(-Math.min(MAX_MESSAGE_CHARS, remainingChars));
        messages.unshift({
          role: message.role,
          text,
          createdAt: Number.isFinite(message.createdAt) ? message.createdAt : updatedAt
        });
        remainingChars -= text.length;
      }
      return {
        id: item.id,
        title: makeConversationTitle(
          item.title || (messages.find((message) => message.role === "user")?.text ?? "New chat")
        ),
        createdAt,
        updatedAt,
        messages
      };
    })
    .sort((a, b) => b.updatedAt - a.updatedAt)
    .slice(0, MAX_CHAT_COUNT);
  const activeId = conversations.some((item) => item.id === source.activeId)
    ? source.activeId
    : conversations[0]?.id ?? null;
  return { version: 1, activeId, conversations };
}
