# ChatUa

Android-мессенджер в стиле Telegram. Kotlin, Jetpack Compose, Room, Firebase.

## Что есть

- Вход и регистрация по email и паролю (Firebase Auth)
- Чаты 1 на 1: найти человека по email и начать переписку (Firestore), синхронизация между устройствами
- Список чатов: закреплённые, аватары, время, счётчик непрочитанных, поиск
- Переписка: пузыри, галочки «отправлено/прочитано», копирование и удаление своих сообщений
- Работает офлайн: переписка хранится в Room, сообщения уходят, когда появляется сеть
- Светлая и тёмная темы в цветах Telegram

Без Firebase приложение запускается в **демо-режиме**: локальные чаты и бот (`/help`, `/time`, `/joke`).

## Подключение Firebase

1. [console.firebase.google.com](https://console.firebase.google.com) → **Add project**.
2. В проекте: **Add app → Android**, package name: `com.chatua.app`. Скачайте `google-services.json`.
3. **Build → Authentication → Sign-in method** → включите **Email/Password**.
4. **Build → Firestore Database → Create database**, затем вкладка **Rules** — вставьте содержимое `firestore.rules` из этого репозитория и нажмите **Publish**.
5. Положите `google-services.json` в папку `app/` и закоммитьте. Либо добавьте его содержимое в секрет репозитория `GOOGLE_SERVICES_JSON` (Settings → Secrets and variables → Actions).
6. Пересоберите приложение: GitHub Actions соберёт APK сам, либо запустите из Android Studio.

## Структура данных Firestore

```
users/{uid}                     name, email, emailLower
chats/{uidA_uidB}               members[2], memberNames{uid: имя}, createdAt, readAt{uid: время}
chats/{chatId}/messages/{id}    senderId, text, timestamp
```

## Ограничения

- Только личные чаты 1 на 1. Группы, каналы, медиа, голосовые, пуш-уведомления в фоне — пока нет.
- Профили читаются всеми вошедшими пользователями (нужно для поиска по email). Для публичного релиза стоит вынести поиск в Cloud Function.
- Чат нельзя удалить; чужие сообщения нельзя удалить.

## Сборка

Нужны Android Studio (Koala или новее) и JDK 17. Откройте папку проекта, дождитесь синхронизации Gradle и запустите `app` (Android 8.0+).
Без Android Studio: GitHub → Actions → Android CI → артефакт `ChatUa-debug-apk`.

## Структура кода

```
app/src/main/java/com/chatua/app/
├── MainActivity.kt        навигация, переключение вход ↔ чаты
├── ChatUaApp.kt           контейнер зависимостей
├── data/                  Room, ChatRepository, FirebaseBackend, демо-бот
└── ui/                    auth, chatlist, chat, settings, theme
```


## @username и фишки в стиле Telegram

- У каждого пользователя уникальный `@username` (латиница, цифры, `_`, 5–32 символа). Он задаётся при регистрации, меняется в настройках. Старым аккаунтам приложение предложит выбрать имя при первом входе.
- Новый чат: ✏️ → введите `@username` или email.
- Ответ на сообщение (с переходом к оригиналу по нажатию на цитату), редактирование своих сообщений (метка «изм.»), разделители дней, панель эмодзи.
- Статус собеседника: «печатает…», «в сети», «был(а) в сети …».

**После обновления обязательно заново опубликуйте `firestore.rules`** (Firestore Database → Rules → Publish): в них добавлена коллекция `usernames` и правка сообщений. Без этого регистрация и смена имени вернут ошибку доступа.
