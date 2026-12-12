package com.example.streaming

import com.example.audio.GoalAudioMixer
import com.example.audio.GoalAudioPlayer
import com.example.model.MatchState
import com.example.model.StreamSettings
import com.example.model.TeamInfo
import com.example.model.VideoProfile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BroadcastCoreTest {

    // --- RTMP URL Parsing & H.264 AVCC Packaging ---

    @Test
    fun parseRtmpUrl_parsesStandardYoutubeRtmpAndRtmps() {
        val publisher = RtmpPublisher()

        val rtmp = publisher.parseRtmpUrl("rtmp://a.rtmp.youtube.com/live2/abcd-1234-efgh-5678")
        assertFalse(rtmp.isTls)
        assertEquals("a.rtmp.youtube.com", rtmp.host)
        assertEquals(1935, rtmp.port)
        assertEquals("live2", rtmp.app)
        assertEquals("abcd-1234-efgh-5678", rtmp.streamKey)
        assertEquals("rtmp://a.rtmp.youtube.com:1935/live2", rtmp.tcUrl)

        val rtmps = publisher.parseRtmpUrl("rtmps://a.rtmps.youtube.com:443/live2/my-secret-key")
        assertTrue(rtmps.isTls)
        assertEquals("a.rtmps.youtube.com", rtmps.host)
        assertEquals(443, rtmps.port)
        assertEquals("live2", rtmps.app)
        assertEquals("my-secret-key", rtmps.streamKey)
        assertEquals("rtmps://a.rtmps.youtube.com:443/live2", rtmps.tcUrl)
    }

    @Test(expected = IOException::class)
    fun parseRtmpUrl_rejectsMissingStreamKey() {
        RtmpPublisher().parseRtmpUrl("rtmp://a.rtmp.youtube.com/live2")
    }

    @Test(expected = IOException::class)
    fun parseRtmpUrl_rejectsHttpScheme() {
        RtmpPublisher().parseRtmpUrl("https://a.rtmp.youtube.com/live2/key")
    }

    @Test
    fun buildAvcDecoderConfig_stripsStartCodesAndBuildsValidAvcc() {
        val publisher = RtmpPublisher()
        // 4-byte Annex-B SPS + 3-byte Annex-B PPS
        val sps = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0xC0.toByte(), 0x1F, 0xDA.toByte())
        val pps = byteArrayOf(0x00, 0x00, 0x01, 0x68, 0xCE.toByte(), 0x3C, 0x80.toByte())

        val avcc = publisher.buildAvcDecoderConfig(sps, pps)
        assertEquals(0x01.toByte(), avcc[0]) // configurationVersion
        assertEquals(0x42.toByte(), avcc[1]) // AVCProfileIndication (Baseline)
        assertEquals(0xC0.toByte(), avcc[2]) // profile_compatibility
        assertEquals(0x1F.toByte(), avcc[3]) // AVCLevelIndication (3.1)
        assertEquals(0xFF.toByte(), avcc[4]) // lengthSizeMinusOne = 3 (4-byte NALU lengths)
        assertEquals(0xE1.toByte(), avcc[5]) // 1 SPS
        // SPS length = 5 bytes
        assertEquals(0x00.toByte(), avcc[6])
        assertEquals(0x05.toByte(), avcc[7])
        // PPS count = 1 at offset 8 + 5 = 13
        assertEquals(0x01.toByte(), avcc[13])
        // PPS length = 4 bytes
        assertEquals(0x00.toByte(), avcc[14])
        assertEquals(0x04.toByte(), avcc[15])
        assertEquals(20, avcc.size)
    }

    @Test
    fun writeAnnexBAsAvcc_convertsMultiNaluStreamToBigEndianLengthPrefixed() {
        val publisher = RtmpPublisher()
        val annexB = byteArrayOf(
            0x00, 0x00, 0x00, 0x01, 0x65, 0x11, 0x22, // IDR NALU (3 bytes)
            0x00, 0x00, 0x01, 0x06, 0xAA.toByte(),    // SEI NALU (2 bytes)
        )
        val out = ByteArrayOutputStream()
        assertTrue(publisher.writeAnnexBAsAvcc(annexB, out))

        val expected = byteArrayOf(
            0x00, 0x00, 0x00, 0x03, 0x65, 0x11, 0x22,
            0x00, 0x00, 0x00, 0x02, 0x06, 0xAA.toByte(),
        )
        assertArrayEquals(expected, out.toByteArray())
    }

    // --- Independent Goal Audio Mixing & Hardware Volume Mapping ---

    @Test
    fun goalAudioMixer_mixesIndependentlyIntoSilentAndLiveMicPcm() {
        val mixer = GoalAudioMixer()
        val goalSfx = shortArrayOf(10_000, -10_000, 20_000, -20_000)

        // Case 1: Muted / silent mic + 50% goal volume -> exact 50% SFX mixed into broadcast
        mixer.loadPcmSamples(goalSfx, volume = 0.50f)
        val silentMic = ByteArray(8) // 4 samples of 0
        mixer.mixIntoPcm16(silentMic, silentMic.size)
        val mixedOut = ShortArray(4)
        ByteBuffer.wrap(silentMic).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(mixedOut)
        assertEquals(5_000, mixedOut[0].toInt())
        assertEquals(-5_000, mixedOut[1].toInt())
        assertEquals(10_000, mixedOut[2].toInt())
        assertEquals(-10_000, mixedOut[3].toInt())
        assertFalse(mixer.isPlaying())

        // Case 2: 0% goal volume -> leaves mic completely untouched
        mixer.loadPcmSamples(goalSfx, volume = 0f)
        val micBytes = ByteArray(8)
        ByteBuffer.wrap(micBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            .put(shortArrayOf(4_000, 4_000, 4_000, 4_000))
        mixer.mixIntoPcm16(micBytes, micBytes.size)
        val untouched = ShortArray(4)
        ByteBuffer.wrap(micBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(untouched)
        assertArrayEquals(shortArrayOf(4_000, 4_000, 4_000, 4_000), untouched)
    }

    @Test
    fun goalAudioMixer_softClipNeverOverflowsInt16() {
        assertEquals(0, GoalAudioMixer.softClip16(0f))
        assertEquals(15_000, GoalAudioMixer.softClip16(15_000f))
        val hotPositive = GoalAudioMixer.softClip16(90_000f)
        val hotNegative = GoalAudioMixer.softClip16(-90_000f)
        assertTrue(hotPositive in 28_000..Short.MAX_VALUE.toInt())
        assertTrue(hotNegative in Short.MIN_VALUE.toInt()..-28_000)
    }

    @Test
    fun goalAudioMixer_resampleToMonoDownmixesAndResamplesCleanly() {
        // Stereo 48kHz (480 frames = 10ms) with L=2000, R=6000 -> mono average = 4000, resampled to 44.1kHz (441 frames)
        val stereoFrames = 480
        val interleaved = ShortArray(stereoFrames * 2) { idx ->
            if (idx % 2 == 0) 2_000 else 6_000
        }
        val mono44k = GoalAudioMixer.resampleToMono(
            interleaved = interleaved,
            channelCount = 2,
            srcSampleRate = 48_000,
            targetSampleRate = 44_100,
        )
        assertEquals(441, mono44k.size)
        assertEquals(4_000, mono44k.first().toInt())
        assertEquals(4_000, mono44k.last().toInt())
    }

    @Test
    fun goalAudioPlayer_computeHardwareVolumeTargetMatchesExactPercentage() {
        // 0% always mutes cleanly
        assertEquals(0 to 0f, GoalAudioPlayer.computeHardwareVolumeTarget(0f, 15))
        // 100% maps to max step with 1.0 fine gain
        assertEquals(15 to 1f, GoalAudioPlayer.computeHardwareVolumeTarget(1f, 15))

        // Arbitrary percentages across 15-step and 25-step Android devices reproduce exact output ratio
        val targets = listOf(0.10f, 0.25f, 0.50f, 0.73f, 0.85f, 1.0f)
        for (maxSteps in listOf(15, 25)) {
            for (requested in targets) {
                val (step, fineGain) = GoalAudioPlayer.computeHardwareVolumeTarget(requested, maxSteps)
                assertTrue(step in 1..maxSteps)
                assertTrue(fineGain in 0f..1f)
                val effective = (step.toFloat() / maxSteps.toFloat()) * fineGain
                assertEquals(requested, effective, 0.001f)
            }
        }
    }

    // --- Connection Speed Test Profile Recommendation & Models ---

    @Test
    fun networkSpeedTester_recommendsOptimalProfileForUploadBandwidth() {
        assertEquals(VideoProfile.HD_720_30, NetworkSpeedTester.recommendProfile(3.2f))
        assertEquals(VideoProfile.HD_720_60, NetworkSpeedTester.recommendProfile(6.2f))
        assertEquals(VideoProfile.FHD_1080_30, NetworkSpeedTester.recommendProfile(8.4f))
        assertEquals(VideoProfile.FHD_1080_60, NetworkSpeedTester.recommendProfile(12.5f))
    }

    @Test
    fun matchStateAndStreamSettings_formatClockTitleAndEndpointCorrectly() {
        val match = MatchState(
            home = TeamInfo(name = "Sueños de Niñez FC", abbreviation = "SNZ", colorArgb = 0xFF00E676),
            away = TeamInfo(name = "Atlético Rival", abbreviation = "RIV", colorArgb = 0xFFE53935),
            elapsedSeconds = 65 * 60 + 9,
        )
        assertEquals("65:09", match.formattedClock())
        assertEquals("Sueños de Niñez FC vs Atlético Rival", match.broadcastTitle())

        val settings = StreamSettings(
            rtmpUrl = "rtmp://a.rtmp.youtube.com/live2/",
            streamKey = "  test-key-99  ",
        )
        assertTrue(settings.hasManualKey)
        assertEquals("rtmp://a.rtmp.youtube.com/live2/test-key-99", settings.fullEndpoint())
    }
}
