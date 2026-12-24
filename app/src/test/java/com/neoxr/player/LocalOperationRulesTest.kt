package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test
class LocalOperationRulesTest {
    @Test fun folderCannotBeCopiedOrMovedIntoItselfOrDescendants() {
        assertFalse(LocalOperationRules.allowedDestination("primary:Movies","primary:Movies"))
        assertFalse(LocalOperationRules.allowedDestination("primary:Movies/","primary:Movies/VR"))
        assertTrue(LocalOperationRules.allowedDestination("primary:Movies","primary:Movies2"))
        assertTrue(LocalOperationRules.allowedDestination("primary:Movies","ABCD:Movies"))
    }
    @Test fun renameRejectsPathComponentsButAcceptsNormalVideoNames() {
        for(name in listOf(".","..",""," ","a/b","a\\b"))assertFalse(LocalOperationRules.validName(name))
        assertTrue(LocalOperationRules.validName("My VR video.mp4"))
    }
}
