package com.neoxr.player

import android.content.Context
import java.net.*
import java.util.concurrent.Executors

object ServerNames {
    private val pool=Executors.newFixedThreadPool(3)
    private val pending=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun cached(context:Context,host:String):String?=context.getSharedPreferences("neoxr",0).getString("serverName:$host",null)?.takeIf{it.isNotBlank()}
    fun lookup(context:Context,host:String,advertised:String?=null,done:(String?)->Unit) {
        val prefs=context.getSharedPreferences("neoxr",0)
        if(!advertised.isNullOrBlank()){
            prefs.edit().putString("serverName:$host",advertised).putLong("serverNameTime:$host",System.currentTimeMillis()).apply();done(advertised);return
        }
        val cached=cached(context,host)
        if(System.currentTimeMillis()-prefs.getLong("serverNameTime:$host",0)<3600000){done(cached);return}
        done(cached)
        if(!pending.add(host))return
        val started=System.currentTimeMillis()
        pool.execute {
            val name=runCatching {
                val address=InetAddress.getByName(host)
                val dns=address.canonicalHostName.trimEnd('.')
                if(dns!=host && dns!=address.hostAddress)dns else {
                    if(address !is Inet4Address)null else DatagramSocket().use { socket ->
                        socket.soTimeout=500
                        val id=(System.nanoTime()and 65535).toInt()
                        val request=ByteArray(50)
                        request[0]=(id ushr 8).toByte();request[1]=id.toByte();request[5]=1;request[12]=32
                        request[13]='C'.code.toByte();request[14]='K'.code.toByte()
                        for(i in 15..44)request[i]='A'.code.toByte()
                        request[47]=0x21;request[49]=1
                        socket.send(DatagramPacket(request,request.size,address,137))
                        val response=DatagramPacket(ByteArray(4096),4096);socket.receive(response)
                        val bytes=response.data.copyOf(response.length)
                        if(bytes.size<2 || bytes[0]!=request[0] || bytes[1]!=request[1])null else NetbiosNames.parse(bytes)
                    }
                }
            }.getOrNull()
            val resolved=if(prefs.getLong("serverNameTime:$host",0)>started)cached(context,host)?:name else name
            prefs.edit().putString("serverName:$host",resolved?:"").putLong("serverNameTime:$host",System.currentTimeMillis()).apply()
            pending.remove(host);done(resolved)
        }
    }
}
