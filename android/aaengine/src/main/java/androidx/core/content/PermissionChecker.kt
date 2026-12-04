package androidx.core.content

import android.content.Context
import android.content.pm.PackageManager

/** Stub de androidx.core.content.PermissionChecker: só checagem de permissão (sem AppOps). */
object PermissionChecker {
    const val PERMISSION_GRANTED = PackageManager.PERMISSION_GRANTED
    const val PERMISSION_DENIED = PackageManager.PERMISSION_DENIED
    const val PERMISSION_DENIED_APP_OP = -2

    @JvmStatic
    fun checkSelfPermission(context: Context, permission: String): Int =
        ContextCompat.checkSelfPermission(context, permission)
}
