const express = require('express');
const { db, admin } = require('./firebase');
const { botByToken, mirrorUid } = require('./bots');
const { pollUpdates, ackUpdatesBefore } = require('./updates');
const { startAllBotListeners } = require('./listener');

const app = express();
app.use(express.json({ limit: '2mb' }));

function ok(result) {
  return { ok: true, result };
}
function fail(res, code, description) {
  return res.status(code).json({ ok: false, error_code: code, description });
}

// Кожен запит до /bot<token>/... перевіряє токен через bot_tokens (сервер — через Admin SDK, правила на нього не діють).
app.use('/bot:token', async (req, res, next) => {
  const bot = await botByToken(req.params.token);
  if (!bot) return fail(res, 401, 'Unauthorized: невірний токен бота');
  req.bot = bot;
  next();
});

app.all('/bot:token/getMe', (req, res) => {
  const { bot } = req;
  res.json(
    ok({
      id: mirrorUid(bot.username),
      is_bot: true,
      first_name: bot.name,
      username: bot.username,
    }),
  );
});

app.post('/bot:token/sendMessage', async (req, res) => {
  const { bot } = req;
  const { chat_id, text, reply_markup } = req.body || {};
  if (!chat_id || typeof text !== 'string') return fail(res, 400, 'Потрібні chat_id і text');
  const chatId = String(chat_id);
  const botUid = mirrorUid(bot.username);
  try {
    const chatSnap = await db.collection('chats').doc(chatId).get();
    if (!chatSnap.exists || !(chatSnap.data().members || []).includes(botUid)) {
      return fail(res, 403, 'Бот не є учасником цього чату');
    }
    const msgRef = db.collection('chats').doc(chatId).collection('messages').doc();
    const data = {
      senderId: botUid,
      text,
      timestamp: admin.firestore.FieldValue.serverTimestamp(),
      topic: '',
    };
    if (reply_markup) data.replyMarkup = JSON.stringify(reply_markup);
    await msgRef.set(data);
    res.json(
      ok({
        message_id: msgRef.id,
        date: Math.floor(Date.now() / 1000),
        chat: { id: chatId, type: 'private' },
        from: { id: botUid, is_bot: true, first_name: bot.name, username: bot.username },
        text,
      }),
    );
  } catch (e) {
    fail(res, 500, e.message);
  }
});

app.post('/bot:token/setWebhook', async (req, res) => {
  const { bot } = req;
  const { url } = req.body || {};
  await db.collection('bots').doc(bot.username).set({ webhook: url || admin.firestore.FieldValue.delete() }, { merge: true });
  res.json(ok(true));
});

app.post('/bot:token/deleteWebhook', async (req, res) => {
  const { bot } = req;
  await db.collection('bots').doc(bot.username).set({ webhook: admin.firestore.FieldValue.delete() }, { merge: true });
  res.json(ok(true));
});

app.get('/bot:token/getWebhookInfo', (req, res) => {
  res.json(ok({ url: req.bot.webhook || '' }));
});

app.post('/bot:token/setMyCommands', async (req, res) => {
  const { bot } = req;
  const commands = (req.body && req.body.commands) || [];
  await db
    .collection('bots')
    .doc(bot.username)
    .set({ commands: commands.map((c) => ({ command: c.command, description: c.description || '' })) }, { merge: true });
  res.json(ok(true));
});

app.post('/bot:token/answerCallbackQuery', async (req, res) => {
  const { callback_query_id, text, show_alert } = req.body || {};
  if (!callback_query_id) return fail(res, 400, 'Потрібен callback_query_id');
  await db
    .collection('callback_queries')
    .doc(callback_query_id)
    .set({ answer: { text: text || '', show_alert: !!show_alert }, answeredAt: admin.firestore.FieldValue.serverTimestamp() }, { merge: true });
  res.json(ok(true));
});

app.post('/bot:token/answerInlineQuery', async (req, res) => {
  const { inline_query_id, results } = req.body || {};
  if (!inline_query_id) return fail(res, 400, 'Потрібен inline_query_id');
  await db
    .collection('inline_queries')
    .doc(inline_query_id)
    .set({ results: results || [], answeredAt: admin.firestore.FieldValue.serverTimestamp() }, { merge: true });
  res.json(ok(true));
});

// Резервний варіант без вебхука: бот сам опитує нові апдейти.
app.get('/bot:token/getUpdates', async (req, res) => {
  const { bot } = req;
  const offset = req.query.offset != null ? Number(req.query.offset) : null;
  const limit = req.query.limit != null ? Number(req.query.limit) : 100;
  if (offset != null) await ackUpdatesBefore(bot.username, offset);
  const updates = await pollUpdates(bot.username, offset, limit);
  res.json(ok(updates));
});

app.get('/', (req, res) => res.send('ChatUa bot relay працює.'));

const port = process.env.PORT || 3000;
startAllBotListeners();
app.listen(port, () => console.log(`[relay] слухаю на порту ${port}`));
