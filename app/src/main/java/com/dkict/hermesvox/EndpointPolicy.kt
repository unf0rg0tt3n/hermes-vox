package com.dkict.hermesvox
object EndpointPolicy {
    fun validate(value: String, debug: Boolean): String {
        val uri = java.net.URI(value.trim())
        require(uri.host != null && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null)
        require(uri.scheme == "https" || (debug && uri.scheme == "http" && uri.host in setOf("localhost", "127.0.0.1")))
        return uri.toString().trimEnd('/')
    }
}
