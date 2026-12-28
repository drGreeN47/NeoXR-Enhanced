package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test

class LocalVideoRulesTest {
    private fun video(url:String)=LibraryItem(url,url,"Movie.mp4","video")
    @Test fun externallyOpenedDocumentsAreLocalEvenWithoutBrowserKind() {
        assertTrue(LocalVideoRules.isLocalFile(video("content://media/external/video/media/123")))
        assertTrue(LocalVideoRules.isLocalFile(video("file:///storage/emulated/0/Download/Movie.mp4")))
    }
    @Test fun streamsAndFolderRecordsCannotGainLocalFileActions() {
        assertFalse(LocalVideoRules.isLocalFile(video("smb://nas/share/Movie.mp4")))
        assertFalse(LocalVideoRules.isLocalFile(video("https://example.org/Movie.mp4")))
        assertFalse(LocalVideoRules.isLocalFile(video("content://provider/tree/1").copy(kind="localFolder")))
    }
    @Test fun sameNamedFileInAnotherKnownFolderIsRejected() {
        assertFalse(LocalOperationRules.matchesFileGrant("Movie.mp4",100,"primary:Movies/Movie.mp4","Movie.mp4",100,"primary:Download/Movie.mp4"))
        assertTrue(LocalOperationRules.matchesFileGrant("Movie.mp4",100,"primary:Movies/Movie.mp4","Movie.mp4",100,"primary:Movies/Movie.mp4"))
    }
    @Test fun opaqueUriStillChecksNameAndSizeOfExplicitlySelectedFile() {
        assertFalse(LocalOperationRules.matchesFileGrant("Movie.mp4",100,null,"Other.mp4",100,"primary:Download/Other.mp4"))
        assertFalse(LocalOperationRules.matchesFileGrant("Movie.mp4",100,null,"Movie.mp4",200,"primary:Download/Movie.mp4"))
        assertTrue(LocalOperationRules.matchesFileGrant("Movie.mp4",100,null,"Movie.mp4",100,"primary:Download/Movie.mp4"))
    }
    @Test fun knownPathWorksWhenOriginalSizeWasUnavailable() {
        assertTrue(LocalOperationRules.matchesFileGrant("Movie.mp4",-1,"ABCD:Movies/Movie.mp4","Movie.mp4",400,"abcd:Movies/Movie.mp4"))
        assertFalse(LocalOperationRules.matchesFileGrant("Movie.mp4",-1,"primary:Movies/Movie.mp4","Movie.mp4",400,"ABCD:Movies/Movie.mp4"))
    }
}
