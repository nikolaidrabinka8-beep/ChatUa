package com.chatua.app.audio

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** Куда идёт звук разговора: динамик, у уха, наушники со шнуром или Bluetooth-гарнитура. */
enum class AudioRoute { EARPIECE, SPEAKER, WIRED, BLUETOOTH }

/**
 * Выбор аудио-устройства для звонка и группового голосового чата.
 * На Android 12+ (API 31) есть честный `setCommunicationDevice`; на более старых версиях —
 * классическое переключение `isSpeakerphoneOn`/`startBluetoothSco`, как делали звонилки годами.
 */
object AudioRouter {

    /** Какие маршруты сейчас физически доступны (наушники/гарнитура подключены или нет). */
    fun available(am: AudioManager): List<AudioRoute> {
        val routes = linkedSetOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER)
        runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).forEach { d ->
                when (d.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> routes += AudioRoute.BLUETOOTH
                    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> routes += AudioRoute.WIRED
                    else -> {}
                }
            }
        }
        // Порядок как в большинстве звонилок: наушники/гарнитура выше динамика.
        return routes.sortedBy { if (it == AudioRoute.SPEAKER) 1 else 0 }
    }

    fun current(am: AudioManager): AudioRoute {
        if (Build.VERSION.SDK_INT >= 31) {
            return when (am.communicationDevice?.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioRoute.BLUETOOTH
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> AudioRoute.WIRED
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioRoute.SPEAKER
                else -> AudioRoute.EARPIECE
            }
        }
        return when {
            am.isBluetoothScoOn -> AudioRoute.BLUETOOTH
            am.isSpeakerphoneOn -> AudioRoute.SPEAKER
            else -> AudioRoute.EARPIECE
        }
    }

    fun select(am: AudioManager, route: AudioRoute) {
        if (Build.VERSION.SDK_INT >= 31) {
            if (route == AudioRoute.EARPIECE || route == AudioRoute.SPEAKER) {
                val type = if (route == AudioRoute.SPEAKER) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                am.availableCommunicationDevices.firstOrNull { it.type == type }?.let { am.setCommunicationDevice(it) }
            } else {
                val wantType = if (route == AudioRoute.BLUETOOTH) {
                    setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
                } else {
                    setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
                }
                am.availableCommunicationDevices.firstOrNull { it.type in wantType }?.let { am.setCommunicationDevice(it) }
            }
            return
        }
        // До API 31 Bluetooth SCO надо явно запускать/останавливать, а не просто выбирать устройство.
        when (route) {
            AudioRoute.BLUETOOTH -> {
                am.isSpeakerphoneOn = false
                runCatching { am.startBluetoothSco() }
                am.isBluetoothScoOn = true
            }
            AudioRoute.SPEAKER -> {
                runCatching { am.stopBluetoothSco() }
                am.isBluetoothScoOn = false
                am.isSpeakerphoneOn = true
            }
            AudioRoute.EARPIECE, AudioRoute.WIRED -> {
                runCatching { am.stopBluetoothSco() }
                am.isBluetoothScoOn = false
                am.isSpeakerphoneOn = false
            }
        }
    }
}
