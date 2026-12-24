package com.neoxr.player
import org.junit.Assert.*
import org.junit.Test
class PlaybackPathTest {
    @Test fun smbLabelContainsFullPathWithoutCredentials() {
        assertEquals("smb://192.168.1.2/Share/My Movie.mp4",PlaybackPath.address("smb://user:secret@192.168.1.2/Share/My%20Movie.mp4"))
    }
    @Test fun streamAddressOmitsSignedQueryAndKeepsDecodedFileName() {
        assertEquals("https://example.com:8443/videos/film+one.mp4",PlaybackPath.address("https://user:secret@example.com:8443/videos/film+one.mp4?token=secret#fragment"))
    }
    @Test fun localFolderJoinDoesNotDuplicateSeparator() {
        assertEquals("/storage/emulated/0/Movies/film.mp4",PlaybackPath.join("/storage/emulated/0/Movies/","film.mp4"))
    }
}
