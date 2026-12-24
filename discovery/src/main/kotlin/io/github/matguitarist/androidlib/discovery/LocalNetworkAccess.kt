package io.github.matguitarist.androidlib.discovery

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * On Android 17, an app reaches the local network only once the person allows it. That covers discovery and plain sockets to
 * 192.168.x.x alike. It holds for an app that targets Android 17, and for any app whose manifest names the permission,
 * whatever it targets: this module's manifest does. Before looking:
 * `if (LocalNetworkAccess.isMissing(context)) launcher.launch(LocalNetworkAccess.PERMISSION)`,
 * with a `rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission())`.
 *
 * An app that targets an older Android can stay out of it, with nothing to ask, by taking the line back in its manifest:
 * `<uses-permission android:name="android.permission.ACCESS_LOCAL_NETWORK" tools:node="remove" />`.
 */
object LocalNetworkAccess {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    private const val ANDROID_17 = 37

    fun isMissing(context: Context): Boolean =
        Build.VERSION.SDK_INT >= ANDROID_17 &&
            context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED &&
            (context.applicationInfo.targetSdkVersion >= ANDROID_17 || isDeclared(context))

    private fun isDeclared(context: Context): Boolean =
        context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().contains(PERMISSION)
}
