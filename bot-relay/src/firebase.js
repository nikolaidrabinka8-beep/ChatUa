const admin = require('firebase-admin');

function initFirebase() {
  if (admin.apps.length) return admin.app();

  // Сервіс-акаунт передається як JSON у змінній середовища FIREBASE_SERVICE_ACCOUNT
  // (вставити весь вміст завантаженого файлу ключа одним рядком), щоб нічого не лежало у репозиторії.
  const raw = process.env.FIREBASE_SERVICE_ACCOUNT;
  if (!raw) {
    throw new Error('Немає змінної середовища FIREBASE_SERVICE_ACCOUNT (JSON ключа сервіс-акаунта Firebase).');
  }
  const serviceAccount = JSON.parse(raw);
  return admin.initializeApp({
    credential: admin.credential.cert(serviceAccount),
  });
}

const app = initFirebase();
const db = admin.firestore(app);

module.exports = { admin, db };
