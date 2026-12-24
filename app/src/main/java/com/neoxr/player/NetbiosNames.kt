package com.neoxr.player

/** NetBIOS node-status name table, with strict packet bounds checking. */
object NetbiosNames {
    fun parse(packet:ByteArray):String? = runCatching {
        fun word(offset:Int):Int {require(offset+1<packet.size);return ((packet[offset].toInt()and 255)shl 8)or(packet[offset+1].toInt()and 255)}
        fun skipName(start:Int):Int {
            var offset=start
            repeat(128){
                require(offset<packet.size)
                val length=packet[offset].toInt()and 255
                if(length==0)return offset+1
                if(length and 0xC0==0xC0){require(offset+1<packet.size);return offset+2}
                require(length<=63 && offset+1+length<=packet.size);offset+=length+1
            }
            error("Invalid name")
        }
        require(packet.size>=12)
        var offset=12
        repeat(word(4)){offset=skipName(offset)+4;require(offset<=packet.size)}
        repeat(word(6)){
            offset=skipName(offset);require(offset+10<=packet.size)
            val type=word(offset);val length=word(offset+8);val data=offset+10
            require(data+length<=packet.size)
            if(type==0x21 && length>0) {
                val count=packet[data].toInt()and 255
                require(1+count*18<=length)
                for(index in 0 until count){
                    val nameOffset=data+1+index*18
                    val suffix=packet[nameOffset+15].toInt()and 255
                    val flags=word(nameOffset+16)
                    val name=String(packet,nameOffset,15,Charsets.US_ASCII).trim()
                    if(flags and 0x8000==0 && suffix in listOf(0,0x20) && name.isNotEmpty() && name!="*")return name
                }
            }
            offset=data+length
        }
        null
    }.getOrNull()
}
