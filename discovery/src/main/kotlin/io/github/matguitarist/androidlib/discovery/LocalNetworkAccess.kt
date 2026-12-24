package io.github.matguitarist.androidlib.discovery

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Android 17 lets an app that targets it (SDK 37) reach the local network only once the person allows it. That covers
 * discovery and plain sockets to 192.168.x.x alike. Before looking:
 * `if (LocalNetworkAccess.isMissing(context)) launcher.launch(LocalNetworkAccess.PERMISSION)`,
 * with a `rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission())`.
 */
object LocalNetworkAccess {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    private const val ANDROID_17 = 37

    fun isMissing(context: Context): Boolean =
        Build.VERSION.SDK_INT >= ANDROID_17 &&
            context.applicationInfo.targetSdkVersion >= ANDROID_17 &&
            context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED
}
