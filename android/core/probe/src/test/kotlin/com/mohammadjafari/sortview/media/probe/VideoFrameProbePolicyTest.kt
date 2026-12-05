package com.mohammadjafari.sortview.media.probe

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFrameProbePolicyTest {

    private val supportedMimes = setOf("video/avc", "video/hevc")

    @Test
    fun quickModeDoesNotClaimDeepCodecVerification() {
        assertEquals(
            DeepVideoFrameProbeDecision.SKIP,
            deepVideoFrameProbeDecision(
                ProbeDepth.QUICK,
                hasReadableSample = true,
                videoMime = "video/unknown",
                isHdrVideo = false,
                supportedVideoMimes = supportedMimes,
            ),
        )
    }

    @Test
    fun deepModeSamplesFramesOnlyForAReportedSupportedCodec() {
        assertEquals(
            DeepVideoFrameProbeDecision.SAMPLE_FRAMES,
            deepVideoFrameProbeDecision(
                ProbeDepth.DEEP,
                hasReadableSample = true,
                videoMime = "VIDEO/AVC",
                isHdrVideo = false,
                supportedVideoMimes = supportedMimes,
            ),
        )
    }

    @Test
    fun unsupportedCodecIsNotMistakenForSuccessfulDeepVerification() {
        assertEquals(
            DeepVideoFrameProbeDecision.UNSUPPORTED_CODEC,
            deepVideoFrameProbeDecision(
                ProbeDepth.DEEP,
                hasReadableSample = true,
                videoMime = "video/av01",
                isHdrVideo = false,
                supportedVideoMimes = supportedMimes,
            ),
        )
    }

    @Test
    fun missingCodecListOrMimeIsReportedAsUnavailable() {
        assertEquals(
            DeepVideoFrameProbeDecision.CODEC_CHECK_UNAVAILABLE,
            deepVideoFrameProbeDecision(
                ProbeDepth.DEEP,
                hasReadableSample = true,
                videoMime = "video/avc",
                isHdrVideo = false,
                supportedVideoMimes = null,
            ),
        )
        assertEquals(
            DeepVideoFrameProbeDecision.CODEC_CHECK_UNAVAILABLE,
            deepVideoFrameProbeDecision(
                ProbeDepth.DEEP,
                hasReadableSample = true,
                videoMime = null,
                isHdrVideo = false,
                supportedVideoMimes = supportedMimes,
            ),
        )
    }

    @Test
    fun hdrAndMissingSamplesKeepTheirExistingConservativePaths() {
        assertEquals(
            DeepVideoFrameProbeDecision.SKIP,
            deepVideoFrameProbeDecision(
                ProbeDepth.DEEP,
                hasReadableSample = true,
                videoMime = "video/avc",
                isHdrVideo = true,
                supportedVideoMimes = supportedMimes,
            ),
        )
        assertEquals(
            DeepVideoFrameProbeDecision.SKIP,
            deepVideoFrameProbeDecision(
                ProbeDepth.DEEP,
                hasReadableSample = false,
                videoMime = "video/av01",
                isHdrVideo = false,
                supportedVideoMimes = supportedMimes,
            ),
        )
    }
}
