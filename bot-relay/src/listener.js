const { db } = require('./firebase');
const { mirrorUid } = require('./bots');
const { deliverUpdate } = require('./updates');

// Слідкуємо за живими підписками, щоб не плодити дублі при перестворенні бота/чату.
const chatWatchers = new Map(); // chatId -> unsubscribe
const botChatsWatchers = new Map(); // username -> unsubscribe

function userDoc(uid) {
  return db.collection('users').doc(uid).get().then((s) => (s.exists ? s.data() : null));
}

/** Перетворює документ повідомлення Firestore на Telegram-подібний update і надсилає боту. */
async function handleIncomingMessage(bot, chatId, msgId, data) {
  if (!data || data.senderId === mirrorUid(bot.username)) return; // ігноруємо власні повідомлення бота
  if (typeof data.text !== 'string') return; // поки що лише текстові повідомлення (медіа — наступний крок)

  const sender = (await userDoc(data.senderId)) || {};
  const update = {
    message: {
      message_id: msgId,
      date: Math.floor(Date.now() / 1000),
      chat: { id: chatId, type: 'private' },
      from: {
        id: data.senderId,
        is_bot: false,
        first_name: sender.name || data.senderId,
        username: sender.username || undefined,
      },
      text: data.text,
    },
  };
  await deliverUpdate(bot, update);
}

/** Слухає нові повідомлення в одному чаті (де бот — учасник) і пересилає боту ті, що не від нього самого. */
function watchChatMessages(bot, chatId) {
  if (chatWatchers.has(chatId)) return;
  let first = true;
  const unsub = db
    .collection('chats')
    .doc(chatId)
    .collection('messages')
    .orderBy('timestamp', 'desc')
    .limit(20)
    .onSnapshot(
      (snap) => {
        if (first) {
          first = false; // пропускаємо історію — боту йдуть лише нові повідомлення від моменту запуску
          return;
        }
        snap.docChanges().forEach((ch) => {
          if (ch.type === 'added') {
            handleIncomingMessage(bot, chatId, ch.doc.id, ch.doc.data()).catch((e) =>
              console.error('[relay] помилка обробки повідомлення', e),
            );
          }
        });
      },
      (err) => console.error(`[relay] слухач повідомлень чату ${chatId} впав`, err),
    );
  chatWatchers.set(chatId, unsub);
}

/** Слухає чати, учасником яких є бот, і під'єднує слухача повідомлень до кожного нового. */
function watchBotChats(bot) {
  const uid = mirrorUid(bot.username);
  if (botChatsWatchers.has(bot.username)) return;
  const unsub = db
    .collection('chats')
    .where('members', 'array-contains', uid)
    .onSnapshot(
      (snap) => {
        snap.docChanges().forEach((ch) => {
          if (ch.type === 'added' || ch.type === 'modified') watchChatMessages(bot, ch.doc.id);
        });
      },
      (err) => console.error(`[relay] слухач чатів бота ${bot.username} впав`, err),
    );
  botChatsWatchers.set(bot.username, unsub);
}

/** Слухає нові callback_queries/inline_queries, адресовані ботам, і пересилає як Telegram update. */
function watchQueries() {
  let firstCb = true;
  db.collection('callback_queries').onSnapshot((snap) => {
    if (firstCb) {
      firstCb = false;
      return;
    }
    snap.docChanges().forEach(async (ch) => {
      if (ch.type !== 'added') return;
      const data = ch.doc.data();
      const bot = await getBotCached(data.botUsername);
      if (!bot) return;
      const from = (await userDoc(data.fromUid)) || {};
      await deliverUpdate(bot, {
        callback_query: {
          id: ch.doc.id,
          from: { id: data.fromUid, is_bot: false, first_name: from.name || data.fromUid, username: from.username },
          message: { message_id: data.messageId, chat: { id: data.chatId, type: 'private' } },
          data: data.data,
        },
      });
    });
  });

  let firstIq = true;
  db.collection('inline_queries').onSnapshot((snap) => {
    if (firstIq) {
      firstIq = false;
      return;
    }
    snap.docChanges().forEach(async (ch) => {
      if (ch.type !== 'added') return;
      const data = ch.doc.data();
      const bot = await getBotCached(data.botUsername);
      if (!bot) return;
      const from = (await userDoc(data.fromUid)) || {};
      await deliverUpdate(bot, {
        inline_query: {
          id: ch.doc.id,
          from: { id: data.fromUid, is_bot: false, first_name: from.name || data.fromUid, username: from.username },
          query: data.query || '',
          offset: '',
        },
      });
    });
  });
}

const botCache = new Map();
async function getBotCached(username) {
  if (!username) return null;
  if (botCache.has(username)) return botCache.get(username);
  const snap = await db.collection('bots').doc(username).get();
  const bot = snap.exists ? { username, ...snap.data() } : null;
  botCache.set(username, bot);
  setTimeout(() => botCache.delete(username), 30000);
  return bot;
}

/** Запускає і підтримує слухачі для всіх зареєстрованих ботів (виклик один раз при старті сервера). */
function startAllBotListeners() {
  db.collection('bots').onSnapshot(
    (snap) => {
      snap.docChanges().forEach((ch) => {
        if (ch.type === 'added' || ch.type === 'modified') {
          const bot = { username: ch.doc.id, ...ch.doc.data() };
          botCache.set(bot.username, bot);
          watchBotChats(bot);
        }
      });
    },
    (err) => console.error('[relay] слухач списку ботів впав', err),
  );
  watchQueries();
}

module.exports = { startAllBotListeners };
