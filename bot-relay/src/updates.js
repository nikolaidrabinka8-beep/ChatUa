const fetch = require('node-fetch');
const { db, admin } = require('./firebase');

let updateCounter = Date.now();
function nextUpdateId() {
  updateCounter += 1;
  return updateCounter;
}

/**
 * Доставляє update боту: якщо у бота заданий webhook — POST туди (як у Telegram).
 * Якщо webhook не заданий — кладе у чергу bots/{username}/updates_queue/{id} для getUpdates (polling).
 */
async function deliverUpdate(bot, update) {
  update.update_id = nextUpdateId();
  if (bot.webhook) {
    try {
      const res = await fetch(bot.webhook, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(update),
        timeout: 10000,
      });
      if (res.ok) return;
      console.error(`[relay] webhook ${bot.webhook} відповів ${res.status}, кладу в чергу`);
    } catch (e) {
      console.error(`[relay] webhook ${bot.webhook} недоступний (${e.message}), кладу в чергу`);
    }
  }
  await db
    .collection('bots')
    .doc(bot.username)
    .collection('updates_queue')
    .doc(String(update.update_id))
    .set({ ...update, _queuedAt: admin.firestore.FieldValue.serverTimestamp() });
}

/** Для getUpdates: віддає перші `limit` апдейтів з offset'ом >= вказаного і видаляє підтверджені (offset = update_id + 1 наступного запиту). */
async function pollUpdates(username, offset, limit) {
  let q = db.collection('bots').doc(username).collection('updates_queue').orderBy('update_id').limit(limit || 100);
  if (offset != null) q = q.where('update_id', '>=', offset);
  const snap = await q.get();
  const out = [];
  snap.forEach((d) => {
    const data = d.data();
    delete data._queuedAt;
    out.push(data);
  });
  return out;
}

async function ackUpdatesBefore(username, offset) {
  const snap = await db
    .collection('bots')
    .doc(username)
    .collection('updates_queue')
    .where('update_id', '<', offset)
    .get();
  const batch = db.batch();
  snap.forEach((d) => batch.delete(d.ref));
  if (!snap.empty) await batch.commit();
}

function chatIdFor(aUid, bUid) {
  return [aUid, bUid].sort().join('_');
}

module.exports = { deliverUpdate, pollUpdates, ackUpdatesBefore, chatIdFor };
