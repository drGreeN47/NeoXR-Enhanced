package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test

class BrowserSortingTest {
    private fun item(name:String,size:Long=-1,created:Long=0,folder:Boolean=false)=LibraryItem(name,name,name,if(folder)"localFolder"else"localVideo",size=size,created=created)
    @Test fun folderGroupingAndNameDirectionAreStable() {
        val input=listOf(item("z"),item("b",folder=true),item("a"))
        assertEquals(listOf("b","a","z"),BrowserSorting.sort(input,0,false,emptyList()).map{it.name})
        assertEquals(listOf("b","z","a"),BrowserSorting.sort(input,0,true,emptyList()).map{it.name})
    }
    @Test fun zeroByteFilesAreKnownButMissingMetadataAlwaysComesLast() {
        val input=listOf(item("unknown"),item("zero",0),item("large",100))
        assertEquals(listOf("zero","large","unknown"),BrowserSorting.sort(input,1,false,emptyList()).map{it.name})
        assertEquals(listOf("large","zero","unknown"),BrowserSorting.sort(input,1,true,emptyList()).map{it.name})
        val dates=listOf(item("unknown"),item("older",created=10),item("newer",created=20))
        assertEquals(listOf("newer","older","unknown"),BrowserSorting.sort(dates,2,true,emptyList()).map{it.name})
    }
    @Test fun lastViewedMatchesPlaybackUrlRatherThanFavoriteKey() {
        val a=item("a");val b=item("b");val unseen=item("unseen")
        val history=listOf(a.copy(key="other-key",time=20),b.copy(time=10))
        assertEquals(listOf("a","b","unseen"),BrowserSorting.sort(listOf(b,unseen,a),3,true,history).map{it.name})
    }
    @Test fun displayedLastViewedUsesSameFolderAndVolumeAsSorting() {
        val folder=LibraryItem("folder","Movies/","Movies","localFolder")
        val history=listOf(
            LibraryItem("one","content://one","one","localVideo","Movies/VR/",time=20),
            LibraryItem("two","content://two","two","localVideo","Movies2/",time=30),
            LibraryItem("sd","content://sd","sd","localVideo","Movies/",time=40,volume="other"))
        assertEquals(20L,BrowserSorting.lastViewed(folder,history))
        assertEquals(listOf("folder","never"),BrowserSorting.sort(listOf(
            folder.copy(key="never",url="Never/"),folder),3,true,history).map{it.key})
    }
    @Test fun bothDateDirectionsKeepUnknownValuesLast() {
        val older=item("older",created=10)
        val newer=item("newer",created=20)
        val unseen=item("unseen")
        val input=listOf(unseen,newer,older)
        val history=listOf(older.copy(time=10),newer.copy(time=20))
        for(method in listOf(2,3)) {
            assertEquals(listOf("older","newer","unseen"),BrowserSorting.sort(input,method,false,history).map{it.name})
            assertEquals(listOf("newer","older","unseen"),BrowserSorting.sort(input,method,true,history).map{it.name})
        }
    }
}
