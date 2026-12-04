package androidx.core.content

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor

/** Stub mínimo de androidx.core.content.ContextCompat (sem AndroidX no APK; ADR-016). */
object ContextCompat {
    const val RECEIVER_VISIBLE_TO_INSTANT_APPS = 1
    const val RECEIVER_EXPORTED = 2
    const val RECEIVER_NOT_EXPORTED = 4

    @JvmStatic
    fun registerReceiver(context: Context, receiver: BroadcastReceiver?, filter: IntentFilter, flags: Int): Intent? =
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, flags)
        else context.registerReceiver(receiver, filter)

    @JvmStatic
    fun registerReceiver(context: Context, receiver: BroadcastReceiver?, filter: IntentFilter, permission: String?, handler: Handler?, flags: Int): Intent? =
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, permission, handler, flags)
        else context.registerReceiver(receiver, filter, permission, handler)

    @JvmStatic
    fun checkSelfPermission(context: Context, permission: String): Int {
        if (Build.VERSION.SDK_INT >= 23) return context.checkSelfPermission(permission)
        return context.checkPermission(permission, android.os.Process.myPid(), android.os.Process.myUid())
    }

    @JvmStatic
    fun getMainExecutor(context: Context): Executor {
        if (Build.VERSION.SDK_INT >= 28) return context.mainExecutor
        val h = Handler(Looper.getMainLooper())
        return Executor { h.post(it) }
    }

    @JvmStatic
    fun getColor(context: Context, id: Int): Int =
        if (Build.VERSION.SDK_INT >= 23) context.getColor(id) else @Suppress("DEPRECATION") context.resources.getColor(id)
}
