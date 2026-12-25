package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import com.example.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Plays DeloCraft's bundled stereo intro track (`res/raw/delocraft_intro.mp3`, 4.00s synced core
 * with a curved 0.65s hall fade-out tail to 4.65s):
 *  - Respects device Silent and Vibrate modes (`AudioManager.RINGER_MODE_NORMAL`).
 *  - Routes Normal-mode playback through `USAGE_MEDIA` / `CONTENT_TYPE_MUSIC` so the score
 *    plays reliably over media volume on phones, tablets, TVs, and emulators.
 *  - Prepares hardware-decoded MP3 off the main thread so sample 0 and frame 0 lock together.
 *  - Releases immediately on early disposal, or lets the final curved tail finish cleanly
 *    after normal completion and self-releases in `OnCompletionListener`.
 */
class IntroAudioPlayer {
    private val lock = Any()

    @Volatile
    private var released = false

    @Volatile
    private var allowTailToFinish = false
    private var mediaPlayer: MediaPlayer? = null

    /**
     * Prepares and starts the bundled intro MP3 off the main thread.
     * Returns `true` if playback actually started (false when muted by Silent/Vibrate or on error).
     */
    suspend fun prepareAndPlay(context: Context): Boolean {
        if (released) return false

        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && !isRingerNormal(am.ringerMode)) {
            Log.d(TAG, "Skipping intro audio: ringerMode=${am.ringerMode} (respecting Silent/Vibrate)")
            return false
        }
        if (am != null) {
            val musicVol = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)
            if (musicVol == 0) {
                Log.w(TAG, "Device media volume is 0; intro audio will play silently.")
            }
        }

        val prepared = withContext(Dispatchers.IO) {
            try {
                val mp = MediaPlayer()
                try {
                    mp.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    val afd = context.resources.openRawResourceFd(R.raw.delocraft_intro)
                    afd.use {
                        mp.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                    }
                    mp.isLooping = false
                    mp.setVolume(1.0f, 1.0f)
                    mp.setOnErrorListener { player, what, extra ->
                        Log.w(TAG, "Intro MediaPlayer error: what=$what extra=$extra")
                        releaseSpecific(player)
                        true
                    }
                    mp.setOnCompletionListener { player ->
                        releaseSpecific(player)
                    }
                    mp.prepare()
                    mp
                } catch (e: CancellationException) {
                    safeRelease(mp)
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to prepare bundled intro MP3", t)
                    safeRelease(mp)
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Unexpected error initializing intro MediaPlayer", t)
                null
            }
        } ?: return false

        val shouldStart = synchronized(lock) {
            if (released) {
                false
            } else {
                mediaPlayer = prepared
                true
            }
        }

        if (!shouldStart) {
            safeRelease(prepared)
            return false
        }

        return try {
            prepared.start()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to start intro MediaPlayer", t)
            releaseSpecific(prepared)
            false
        }
    }

    /**
     * Current hardware playback position in milliseconds when actively playing, or `-1` otherwise.
     */
    fun currentPositionMs(): Int {
        val mp = synchronized(lock) { mediaPlayer } ?: return -1
        return try {
            if (mp.isPlaying) mp.currentPosition else -1
        } catch (_: Throwable) {
            -1
        }
    }

    private fun releaseSpecific(target: MediaPlayer) {
        val owned = synchronized(lock) {
            if (mediaPlayer === target) {
                mediaPlayer = null
                true
            } else {
                false
            }
        }
        if (owned) {
            safeRelease(target)
        }
    }

    private fun safeRelease(player: MediaPlayer?) {
        if (player == null) return
        try {
            if (player.isPlaying) {
                player.stop()
            }
        } catch (_: Throwable) {
        }
        try {
            player.reset()
        } catch (_: Throwable) {
        }
        try {
            player.release()
        } catch (_: Throwable) {
        }
    }

    /**
     * Marks normal completion of the 4.00s visual timeline so the remaining curved hall
     * fade-out tail continues smoothly underneath Home and self-releases in `OnCompletionListener`.
     */
    fun allowTailToFinish() {
        allowTailToFinish = true
    }

    /**
     * Called from `DisposableEffect.onDispose`: lets an actively playing outro tail finish
     * naturally after normal completion, otherwise releases immediately to prevent audio leak.
     */
    fun releaseOnDispose() {
        val toRelease = synchronized(lock) {
            released = true
            val existing = mediaPlayer
            if (existing == null) {
                null
            } else if (allowTailToFinish) {
                val stillPlaying = try {
                    existing.isPlaying
                } catch (_: Throwable) {
                    false
                }
                if (stillPlaying) {
                    // Self-release in OnCompletionListener / OnErrorListener once the tail ends.
                    null
                } else {
                    mediaPlayer = null
                    existing
                }
            } else {
                mediaPlayer = null
                existing
            }
        }
        safeRelease(toRelease)
    }

    fun release() {
        val player = synchronized(lock) {
            released = true
            allowTailToFinish = false
            val existing = mediaPlayer
            mediaPlayer = null
            existing
        }
        safeRelease(player)
    }

    companion object {
        private const val TAG = "IntroAudioPlayer"

        /** Exact length of the synced core dual-track intro (`res/raw/delocraft_intro.mp3` adds a 0.65s curved tail to 4.65s). */
        const val INTRO_DURATION_MS = 4000L

        /** Primary sub-bass drop timestamp in normalized timeline units (3.00s / 4.00s). */
        const val DROP_NORM_T = 0.750f

        /** Secondary bass-and-brass slam timestamp in normalized timeline units (3.18s / 4.00s). */
        const val SECOND_HIT_NORM_T = 0.794f

        /** Final climax sample peak timestamp in normalized timeline units (3.30s / 4.00s). */
        const val PEAK_NORM_T = 0.825f

        internal fun isRingerNormal(ringerMode: Int): Boolean =
            ringerMode == AudioManager.RINGER_MODE_NORMAL
    }
}
