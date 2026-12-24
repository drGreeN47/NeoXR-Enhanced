package com.neoxr.player

object LocalOperationRules {
    fun validName(name:String)=name.isNotBlank() && name !in listOf(".","..") && !name.contains('/') && !name.contains('\\')
    fun allowedDestination(sourceId:String,destinationId:String):Boolean {
        val source=sourceId.trimEnd('/')
        val destination=destinationId.trimEnd('/')
        return destination!=source && !destination.startsWith("$source/")
    }
}
