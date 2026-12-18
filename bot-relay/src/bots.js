const { db } = require('./firebase');

/** uid, під яким бот видно у users/ і яким він є учасником чатів (той самий формат, що й у BotBackend.kt). */
function mirrorUid(username) {
  return `bot_${username}`;
}

/** Знаходить username бота за токеном через колекцію bot_tokens (O(1), пишеться клієнтом при створенні/заміні токена). */
async function usernameForToken(token) {
  const snap = await db.collection('bot_tokens').doc(token).get();
  if (!snap.exists) return null;
  return snap.data().username || null;
}

async function getBot(username) {
  const snap = await db.collection('bots').doc(username).get();
  if (!snap.exists) return null;
  return { username, ...snap.data() };
}

/** Перевіряє токен і повертає документ бота, або null якщо токен невірний. Middleware express викликає це. */
async function botByToken(token) {
  const username = await usernameForToken(token);
  if (!username) return null;
  const bot = await getBot(username);
  if (!bot) return null;
  return bot;
}

module.exports = { mirrorUid, usernameForToken, getBot, botByToken };
