package com.carmore.app

import com.shilapi.xcertplay.airplay.AirPlayConfig
import com.shilapi.xcertplay.airplay.AirPlayMediaHandler
import com.shilapi.xcertplay.airplay.AirPlaySession
import com.shilapi.xcertplay.airplay.AudioCodecKind
import com.shilapi.xcertplay.airplay.AudioStreamCodec

internal enum class WirelessSound(val title: String) {
    ENHANCED("CarPlay 增强"),
    STANDARD("CarPlay 标准"),
    BLUETOOTH("车机蓝牙（试用）"),
}

internal enum class WirelessMusicPath { DIRECT, HOTSPOT }

/** Null is wired, which has no wireless audio overrides. The saved isolation preference is preserved. */
internal data class AudioPlan(
    val choice: WirelessSound?,
    val isolate: Boolean,
    val useCarBluetooth: Boolean = false,
    private val voiceOpus: Boolean = false,
) {
    val preferCarPlay = choice == WirelessSound.ENHANCED && !useCarBluetooth
    val focus = choice != null && choice != WirelessSound.BLUETOOTH
    val holdFocus = choice == WirelessSound.STANDARD
    fun musicPath(direct: Boolean): WirelessMusicPath? = when {
        choice == null || choice == WirelessSound.BLUETOOTH || useCarBluetooth -> null
        direct -> WirelessMusicPath.DIRECT
        else -> WirelessMusicPath.HOTSPOT
    }
    // Run on the startup worker. A PCM-only microphone offer has suppressed ALL wireless
    // audio on some iPhones. The bundled encoder can fill this gap even on Android 8.
    fun prepareVoice(available: () -> Boolean = { com.shilapi.xcertplay.media.OpusEncoderSupport.isAvailable() }): AudioPlan =
        if (preferCarPlay) copy(voiceOpus = runCatching(available).getOrDefault(false)) else this

    fun applyTo(config: AirPlayConfig) = when (choice) {
        WirelessSound.ENHANCED -> config.copy(
            mainBufferedAudio = true, preferWirelessCarPlayMusic = preferCarPlay,
            microphoneOpus = if (preferCarPlay) config.microphone && voiceOpus else config.microphoneOpus,
        )
        WirelessSound.BLUETOOTH -> config.copy(disableAudioOutput = true, mainBufferedAudio = false)
        else -> config
    }
}

internal fun WirelessCarPlaySettings.audioPlan(wireless: Boolean) =
    AudioPlan(
        choice = sound.takeIf { wireless },
        // R41 field reports: the OEM service went away after disconnect and couldn't restore.
        // Keep the persisted value for compatibility. Never force a media disconnect.
        isolate = false,
        useCarBluetooth = wireless && useCarBluetooth,
    )

/** Keep the shared media engine in charge of ports, keys, session ownership and teardown. */
internal class CarMoreAudioHandler(
    private val target: AirPlayMediaHandler,
    private val choice: WirelessSound?,
    private val log: (String) -> Unit,
) : AirPlayMediaHandler by target {
    override fun onAudio(session: AirPlaySession, type: Int, stream: Map<String, Any?>): Map<String, Any?>? {
        val label = (stream["audioType"] as? String)?.lowercase()
        // A cached offer can arrive even after the phone was told to use Bluetooth.
        // Never guess that shared type 100/default or a prompt, Siri or a call is music.
        if (choice == WirelessSound.BLUETOOTH &&
            (type == 100 && label == "media" ||
                type == 102 && (label.isNullOrEmpty() || label == "default" || label == "media"))) {
            log("audio setup type=$type kind=media accepted=false reason=bluetooth_music")
            return null
        }
        val bits = (stream["audioFormat"] as? Number)?.toLong() ?: 0L
        val codec = AudioStreamCodec.fromFormatBits(bits, type).codec
        // Only type 102 is advertised exclusively as AAC music. Type 100 is shared with calls and Siri.
        val classify = choice == WirelessSound.ENHANCED && type == 102 && codec == AudioCodecKind.AAC_LC &&
            (label.isNullOrEmpty() || label == "default")
        val input = if (classify) stream + ("audioType" to "media") else stream
        val kind = when {
            classify || label == "media" -> "media"
            label == null || label == "default" -> "default"
            else -> "other"
        }
        val response = target.onAudio(session, type, input)
        val format = if (bits == 0L) "unknown" else codec.name
        log("audio setup type=$type kind=$kind codec=$format classified=$classify accepted=${response != null}")
        return response
    }

    override fun onBufferedAudio(session: AirPlaySession, stream: Map<String, Any?>): Map<String, Any?>? {
        if (choice == WirelessSound.BLUETOOTH) {
            log("audio setup type=103 kind=media accepted=false reason=bluetooth_music")
            return null
        }
        val response = target.onBufferedAudio(session, stream)
        log("audio setup type=103 kind=media accepted=${response != null}")
        return response
    }

    override fun onTeardown(session: AirPlaySession, type: Int) {
        if (type in 100..103) log("audio teardown type=$type")
        target.onTeardown(session, type)
    }
}
