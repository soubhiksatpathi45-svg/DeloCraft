package com.example.engine

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroAudioPlayerTest {

    @Test
    fun `isRingerNormal allows only normal mode and blocks silent and vibrate`() {
        assertTrue(IntroAudioPlayer.isRingerNormal(AudioManager.RINGER_MODE_NORMAL))
        assertEquals(false, IntroAudioPlayer.isRingerNormal(AudioManager.RINGER_MODE_SILENT))
        assertEquals(false, IntroAudioPlayer.isRingerNormal(AudioManager.RINGER_MODE_VIBRATE))
    }

    @Test
    fun `intro timing constants align monotonically with bundled 4s track`() {
        assertEquals(4000L, IntroAudioPlayer.INTRO_DURATION_MS)
        assertTrue(IntroAudioPlayer.DROP_NORM_T in 0.70f..0.80f)
        assertTrue(IntroAudioPlayer.SECOND_HIT_NORM_T > IntroAudioPlayer.DROP_NORM_T)
        assertTrue(IntroAudioPlayer.PEAK_NORM_T > IntroAudioPlayer.SECOND_HIT_NORM_T)
        assertTrue(IntroAudioPlayer.PEAK_NORM_T < 0.90f)
    }
}
