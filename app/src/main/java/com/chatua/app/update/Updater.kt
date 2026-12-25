package com.chatua.app.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val code: Long,
    val versionName: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val notes: String,
)

enum class UpdateState { IDLE, CHECKING, LATEST, AVAILABLE, DOWNLOADING, READY, NEED_PERMISSION, ERROR }

/**
 * Проверяет последний релиз на GitHub (тег build-N, N = versionCode), скачивает APK и запускает установку.
 */
class Updater(private val context: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(UpdateState.IDLE)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _info = MutableStateFlow<UpdateInfo?>(null)
    val info: StateFlow<UpdateInfo?> = _info.asStateFlow()

    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    /** Окно «Доступно обновление» скрыто пользователем до следующего запуска. */
    private val _dismissed = MutableStateFlow(false)
    val dismissed: StateFlow<Boolean> = _dismissed.asStateFlow()

    private var lastCheck = 0L

    fun reopen() {
        _dismissed.value = false
    }

    fun dismiss() {
        _dismissed.value = true
    }

    /** [force] — по кнопке в настройках; иначе не чаще раза в 10 минут. */
    fun check(force: Boolean = false) {
        val st = _state.value
        if (st == UpdateState.CHECKING || st == UpdateState.DOWNLOADING) return
        if (!force && System.currentTimeMillis() - lastCheck < 10 * 60_000) return
        lastCheck = System.currentTimeMillis()
        _state.value = UpdateState.CHECKING
        scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { fetchLatest() }.getOrNull() }
            val current = currentCode()
            if (found != null && found.code > current) {
                _info.value = found
                _dismissed.value = false
                _state.value = UpdateState.AVAILABLE
            } else {
                _info.value = null
                _state.value = UpdateState.LATEST
            }
        }
    }

    fun startDownload() {
        val info = _info.value ?: return
        if (_state.value == UpdateState.DOWNLOADING) return
        _state.value = UpdateState.DOWNLOADING
        _progress.value = 0f
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { download(info) }.getOrDefault(false) }
            _state.value = if (ok) UpdateState.READY else UpdateState.ERROR
            if (ok) install()
        }
    }

    /**
     * Запускает установку скачанного APK через PackageInstaller.Session — тот же стабильный
     * ключ подписи, что и у установленной версии, поэтому система видит в этом обновление
     * поверх (а не новый пакет): данные приложения не трогаются, пользователь просто жмёт
     * один системный диалог «Оновити», без шагов «встановлення невідомого застосунку».
     */
    fun install() {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NEED_PERMISSION
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        val file = apkFile()
        if (!file.exists()) {
            _state.value = UpdateState.ERROR
            return
        }
        scope.launch(Dispatchers.IO) {
            val ok = runCatching { installViaSession(file) }.isSuccess
            if (!ok) withContext(Dispatchers.Main) { installViaFileProvider(file) }
        }
    }

    /** Вызывает [UpdateInstallReceiver], когда PackageInstaller.Session закончила установку успехом. */
    fun onInstalled() {
        _state.value = UpdateState.IDLE
        _info.value = null
        runCatching { apkFile().delete() }
        // Переоткрываем приложение сами — иначе человек остаётся на системном экране установки.
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        launch?.let { runCatching { context.startActivity(it) } }
    }

    /** Отказ/сбой на системном диалоге подтверждения — возвращаемся к кнопке «Встановити». */
    fun onInstallFailed() {
        _state.value = if (_info.value != null) UpdateState.READY else UpdateState.ERROR
    }

    private fun installViaSession(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching { setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) }
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            file.inputStream().use { input ->
                session.openWrite("chatua_update", 0, file.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(context, UpdateInstallReceiver::class.java).setPackage(context.packageName)
            val pending = PendingIntent.getBroadcast(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    /** Запасной путь (діалог «Встановити» через файл), якщо сесія PackageInstaller не вдалася. */
    private fun installViaFileProvider(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun apkFile() = File(File(context.cacheDir, "updates").apply { mkdirs() }, "ChatUa.apk")

    private fun currentCode(): Long = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    } catch (e: Exception) {
        Long.MAX_VALUE
    }

    private fun fetchLatest(): UpdateInfo? {
        val conn = URL(API_LATEST).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (conn.responseCode != 200) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name")
            val code = tag.removePrefix("build-").toLongOrNull() ?: return null
            val assets = json.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) {
                    return UpdateInfo(
                        code = code,
                        versionName = json.optString("name").ifBlank { tag },
                        apkUrl = a.getString("browser_download_url"),
                        sizeBytes = a.optLong("size"),
                        notes = cleanNotes(json.optString("body")),
                    )
                }
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    /** Убираем служебные строки коммита (Co-Authored-By и т.п.). */
    private fun cleanNotes(body: String): String = body.lines()
        .filterNot { it.startsWith("Co-Authored-By", true) || it.startsWith("Claude-Session", true) }
        .joinToString("\n").trim()

    private fun download(info: UpdateInfo): Boolean {
        val out = apkFile()
        val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        try {
            if (conn.responseCode != 200) return false
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
            var done = 0L
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) _progress.value = (done.toFloat() / total).coerceIn(0f, 1f)
                    }
                }
            }
            return total <= 0 || done == total
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val API_LATEST = "https://api.github.com/repos/nikolaidrabinka8-beep/chatua/releases/latest"
    }
}
