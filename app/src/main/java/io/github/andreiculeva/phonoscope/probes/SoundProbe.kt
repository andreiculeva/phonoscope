package io.github.andreiculeva.phonoscope.probes

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.os.Build
import android.os.Vibrator
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

class SoundProbe(c: Context) : Probe(c) {
    private val am = c.getSystemService(AudioManager::class.java)
    private val codecs by lazy { safe { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.toList() }.orEmpty() }

    override fun Out.fill() {
        val pm = c.packageManager
        group(R.string.g_now) {
            flag("sound.playing", R.string.a_playing) { am.isMusicActive }
            row("sound.output", R.string.a_output) { outputs() }
            row("sound.ringer", R.string.a_ringer) { s(when (am.ringerMode) { 0 -> R.string.a_silent; 1 -> R.string.a_vibrate; else -> R.string.a_ring }) }
            flag("sound.mic", R.string.a_mic_muted) { am.isMicrophoneMute }
            row("sound.recording", R.string.a_recording, R.string.a_recording_note) { am.activeRecordingConfigurations.size.let { if (it == 0) yes(false) else yes(true) } }
            row("sound.mode", R.string.a_mode) { when (am.mode) { 0 -> s(R.string.a_mode_normal); 1 -> s(R.string.a_mode_ring); 2, 3 -> s(R.string.a_mode_call); else -> null } }
        }
        group(R.string.g_volume) {
            for ((stream, label) in listOf(AudioManager.STREAM_MUSIC to R.string.a_media, AudioManager.STREAM_RING to R.string.a_ringtone, AudioManager.STREAM_NOTIFICATION to R.string.a_notification, AudioManager.STREAM_ALARM to R.string.a_alarm, AudioManager.STREAM_VOICE_CALL to R.string.a_call, AudioManager.STREAM_SYSTEM to R.string.a_system))
                safe { am.getStreamVolume(stream) to am.getStreamMaxVolume(stream) }?.let { (v, m) -> add(Item("sound.vol$stream", s(label), "$v / $m", bar = v.toFloat() / m)) }
        }
        group(R.string.g_sound_hw) {
            row("sound.rate", R.string.a_rate) { am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.let { "${Units.n(it.toLong())} Hz" } }
            row("sound.buffer", R.string.a_buffer, R.string.a_buffer_note) { am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.let { s(R.string.a_frames, it) } }
            flag("sound.low", R.string.a_low_latency) { pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY) }
            flag("sound.pro", R.string.a_pro) { pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO) }
            row("sound.mics", R.string.a_mics) { am.microphones.size.takeIf { it > 0 }?.toString() }
            if (Build.VERSION.SDK_INT >= 32) flag("sound.spatial", R.string.a_spatial) { am.spatializer.immersiveAudioLevel != 0 }
            row("sound.devices", R.string.a_devices) { (am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) + am.getDevices(AudioManager.GET_DEVICES_INPUTS)).mapNotNull { kind(it) }.distinct().joinToString() }
            @Suppress("DEPRECATION")
            row("sound.vibrator", R.string.a_vibrator) { (c.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).let { if (!it.hasVibrator()) yes(false) else if (it.hasAmplitudeControl()) s(R.string.a_vib_fine) else yes(true) } }
        }
        group(R.string.g_codecs) {
            for ((mime, label) in listOf("video/av01" to "AV1", "video/hevc" to "H.265 HEVC", "video/avc" to "H.264 AVC", "video/x-vnd.on2.vp9" to "VP9", "video/dolby-vision" to "Dolby Vision", "video/vvc" to "H.266 VVC"))
                row("codec.$mime", label, s(R.string.a_codec_note)) {
                    val hw = codecs.filter { i -> i.supportedTypes.any { it.equals(mime, true) } && i.isHardwareAccelerated && !i.isAlias }
                    val sw = codecs.any { i -> i.supportedTypes.any { it.equals(mime, true) } && !i.isHardwareAccelerated && !i.isEncoder }
                    when { hw.any { !it.isEncoder } && hw.any { it.isEncoder } -> s(R.string.a_codec_both); hw.any { !it.isEncoder } -> s(R.string.a_codec_play); sw -> s(R.string.a_codec_soft); else -> s(R.string.no) }
                }
        }
    }

    private fun outputs(): String? {
        val list = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val best = list.firstOrNull { it.type in setOf(8, 26, 27, 23) } ?: list.firstOrNull { it.type in setOf(3, 4, 22, 11, 12, 5, 9) } ?: list.firstOrNull { it.type == 2 } ?: list.firstOrNull()
        return best?.let { d -> kind(d)?.let { k -> if (d.productName.isNullOrBlank() || d.productName == Build.MODEL) k else "$k, ${d.productName}" } }
    }

    private fun kind(d: AudioDeviceInfo): String? = when (d.type) {
        1 -> s(R.string.a_earpiece); 2, 24 -> s(R.string.a_speaker); 3, 4 -> s(R.string.a_wired); 7, 8, 26, 27, 30 -> "Bluetooth"; 9, 10, 29 -> "HDMI"; 11, 12, 22 -> "USB"; 15 -> s(R.string.a_mic); 23 -> s(R.string.a_hearing); else -> null
    }

    override fun brief() = outputs().orEmpty()
}
