package androidx.core.app

import android.app.Activity
import android.os.Build

/** Stub de androidx.core.app.ActivityCompat. */
object ActivityCompat {
    @JvmStatic
    fun requestPermissions(activity: Activity, permissions: Array<String>, requestCode: Int) {
        if (Build.VERSION.SDK_INT >= 23) activity.requestPermissions(permissions, requestCode)
    }
}
