// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.util.Log

private const val TAG = "DroneboardP"

/**
 * Droneboard P: dictation through the phone's speech recognition service (e.g. Parakeetype) when Offline Speech
 * to Text is not installed. OSTT always wins when it is there, so nothing changes for its users.
 *
 * A service other than OSTT gets the recording the way an OSTT without the file route does: in pieces of at most
 * 60 s through `EXTRA_AUDIO_SOURCE` after the user stopped (its manifest declares no long caller-audio session,
 * see [OsttTranscriber.capabilities]). [extend] makes sure such a service reads each piece to its end.
 */
object SystemRecognizer {
    /** The setting that holds the user's default voice input service ("package/class"). */
    private const val SECURE_VOICE_RECOGNITION_SERVICE = "voice_recognition_service"

    /** Open, on-device services that are picked before any other when the default can't be read. */
    private val PREFERRED = listOf("org.schabi.parakeetype", "dev.brgr.outspoke")

    /** Google's recognizers: never picked on their own, only when they are the user's chosen default. */
    private val AVOIDED_PREFIXES = listOf("com.google.", "com.android.")

    /**
     * Silence that ends an utterance for a fallback service, in ms. Services stop reading caller audio after a
     * short pause (Parakeetype: 1 s), which would drop everything said after the first pause of a piece; a piece
     * is never longer than 60 s, so this lets the end of the piece end the request.
     */
    private const val SILENCE_MS = 120_000L

    /**
     * The speech recognition service to use instead of OSTT, or null when there is none. The user's default
     * voice input service when it can be read, else an open on-device one, else any but Google's.
     */
    fun fallbackComponent(context: Context): ComponentName? = runCatching {
        val services = context.packageManager
            .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { it.serviceInfo }
            .filter { it.exported && it.enabled && it.packageName != context.packageName
                    && it.packageName != OsttTranscriber.OSTT_PACKAGE }
            .map { ComponentName(it.packageName, it.name) }
        val default = runCatching {
            Settings.Secure.getString(context.contentResolver, SECURE_VOICE_RECOGNITION_SERVICE)
                ?.let { ComponentName.unflattenFromString(it) }
        }.getOrNull()
        val chosen = services.firstOrNull { it == default }
            ?: PREFERRED.firstNotNullOfOrNull { p -> services.firstOrNull { it.packageName == p } }
            ?: services.firstOrNull { c -> AVOIDED_PREFIXES.none { c.packageName.startsWith(it) } }
        Log.i(TAG, "speech service instead of OSTT: ${chosen?.flattenToShortString()} (default: ${default?.flattenToShortString()}, " +
            "${services.size} found)")
        chosen
    }.getOrNull()

    /** Adds what a fallback service needs to [intent]; leaves requests to OSTT as they are. */
    fun extend(context: Context, intent: Intent): Intent {
        if (OsttTranscriber.installed(context)) return intent
        return intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_MS)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_MS)
    }
}
