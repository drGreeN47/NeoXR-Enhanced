package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test

class NetbiosNamesTest {
    @Test fun returnsIndividualServerNameAndSkipsGroupNames() {
        val data=ByteArray(12+2+10+1+36)
        data[7]=1;data[12]=0xC0.toByte();data[13]=12
        data[15]=0x21;data[23]=37;data[24]=2
        "WORKGROUP      ".toByteArray().copyInto(data,25)
        data[41]=0x80.toByte()
        "MEDIA-SERVER   ".toByteArray().copyInto(data,43)
        data[58]=0x20
        assertEquals("MEDIA-SERVER",NetbiosNames.parse(data))
    }
    @Test fun truncatedPacketsAndEmptyAnswersDoNotProduceNames() {
        assertNull(NetbiosNames.parse(byteArrayOf(1,2)))
        assertNull(NetbiosNames.parse(ByteArray(12)))
        val broken=ByteArray(20);broken[7]=1;broken[12]=63
        assertNull(NetbiosNames.parse(broken))
    }
}
