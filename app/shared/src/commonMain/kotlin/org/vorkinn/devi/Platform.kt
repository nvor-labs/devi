package org.vorkinn.devi

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
