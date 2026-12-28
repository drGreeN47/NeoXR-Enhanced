package com.neoxr.player

object LocalOperationRules {
    fun matchesFileGrant(name:String,size:Long,documentId:String?,selectedName:String,selectedSize:Long,selectedId:String):Boolean {
        if(name!=selectedName || size>=0 && size!=selectedSize)return false
        return documentId==null || documentId.substringBefore(':').equals(selectedId.substringBefore(':'),true) &&
            documentId.substringAfter(':').trim('/')==selectedId.substringAfter(':').trim('/')
    }
    fun validName(name:String)=name.isNotBlank() && name !in listOf(".","..") && !name.contains('/') && !name.contains('\\')
    fun allowedDestination(sourceId:String,destinationId:String):Boolean {
        val source=sourceId.trimEnd('/')
        val destination=destinationId.trimEnd('/')
        return destination!=source && !destination.startsWith("$source/")
    }
}
