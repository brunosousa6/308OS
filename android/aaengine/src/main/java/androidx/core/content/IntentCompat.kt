package androidx.core.content

import android.content.Intent
import android.os.Build
import android.os.Parcelable

/** Stub mínimo de androidx.core.content.IntentCompat (sem AndroidX no APK; ADR-016). */
object IntentCompat {
    @Suppress("DEPRECATION", "UNCHECKED_CAST")
    @JvmStatic
    fun <T> getParcelableExtra(intent: Intent, name: String, clazz: Class<T>): T? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(name, clazz)
        else (intent.getParcelableExtra<Parcelable>(name) as? T)?.takeIf { clazz.isInstance(it) }
}
