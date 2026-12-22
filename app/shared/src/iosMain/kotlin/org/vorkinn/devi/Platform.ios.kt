@file:Suppress("MatchingDeclarationName") // Platform.<platform>.kt holds the actuals of Platform.kt.

package org.vorkinn.devi

import platform.UIKit.UIDevice

class IOSPlatform : Platform {
    override val name: String = UIDevice.currentDevice.systemName() + " " + UIDevice.currentDevice.systemVersion
}

actual fun getPlatform(): Platform = IOSPlatform()
