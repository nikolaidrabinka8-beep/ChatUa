const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

initializeApp();

/**
 * Новое сообщение в chats/{chatId}/messages/{id} -> push получателю на все его устройства.
 * Отправляем data-сообщение с высоким приоритетом: приложение само рисует уведомление
 * (так учитываются настройки «показывать текст» и язык), даже когда оно закрыто.
 */
exports.notifyOnMessage = onDocumentCreated("chats/{chatId}/messages/{messageId}", async (event) => {
  const message = event.data && event.data.data();
  if (!message) return;

  const db = getFirestore();
  const chatRef = db.collection("chats").doc(event.params.chatId);
  const chat = (await chatRef.get()).data();
  if (!chat || !Array.isArray(chat.members)) return;

  const senderId = message.senderId;
  const recipients = chat.members.filter((uid) => uid !== senderId);
  const senderName = (chat.memberNames && chat.memberNames[senderId]) || "ChatUa";
  const text = String(message.text || "").slice(0, 200);

  for (const uid of recipients) {
    const devices = await db.collection("users").doc(uid).collection("devices").get();
    const tokens = devices.docs.map((d) => d.id);
    if (tokens.length === 0) continue;

    const response = await getMessaging().sendEachForMulticast({
      tokens,
      data: { chatId: event.params.chatId, title: senderName, body: text },
      android: { priority: "high" },
    });

    // Удаляем токены, которые больше не действуют (приложение удалено, выход из аккаунта).
    const stale = [];
    response.responses.forEach((r, i) => {
      const code = r.error && r.error.code;
      if (code === "messaging/registration-token-not-registered" ||
          code === "messaging/invalid-registration-token") {
        stale.push(devices.docs[i].ref.delete());
      }
    });
    await Promise.all(stale);
  }
});
