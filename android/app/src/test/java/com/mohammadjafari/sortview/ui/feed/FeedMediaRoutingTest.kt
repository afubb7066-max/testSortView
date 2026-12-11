package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedMediaRoutingTest {
    @Test
    fun transportStreamRequiresPositiveProbeVerdictBeforeUsingVideoPlayer() {
        val stream = file("clip.TS", MediaGroup.VIDEO)

        assertFalse(playsAsFeedMediaVideo(stream, emptyMap()))
        assertFalse(playsAsFeedMediaVideo(stream, mapOf(stream.path to false)))
        assertTrue(playsAsFeedMediaVideo(stream, mapOf(stream.path to true)))
        assertFalse(isFeedMediaPage(stream, emptyMap()))
        assertTrue(isFeedMediaPage(stream, mapOf(stream.path to true)))
    }

    @Test
    fun regularVideoAndAudioUseMediaPlayerButImagesDoNot() {
        val video = file("clip.mp4", MediaGroup.VIDEO)
        val audio = file("song.mp3", MediaGroup.AUDIO)
        val image = file("photo.jpg", MediaGroup.IMAGE)

        assertTrue(playsAsFeedMediaVideo(video, emptyMap()))
        assertTrue(isFeedMediaPage(video, emptyMap()))
        assertTrue(isFeedMediaPage(audio, emptyMap()))
        assertFalse(isFeedMediaPage(image, emptyMap()))
        assertFalse(isFeedMediaPage(null, emptyMap()))
    }

    private fun file(name: String, group: MediaGroup) =
        SortFile("/media/$name", name, group)
}
