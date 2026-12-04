@file:Suppress("unused")
package androidx.annotation

// Stubs de mesmo nome (sem a dependência AndroidX, ADR-003/ADR-016). Só os símbolos que o código do OHU usa.
// Anotações só de documentação: não exigem nenhum comportamento em runtime.

@Retention(AnnotationRetention.BINARY)
annotation class RequiresApi(val value: Int = 1, val api: Int = 1)

@Retention(AnnotationRetention.BINARY)
annotation class StringRes

@Retention(AnnotationRetention.BINARY)
annotation class RawRes

@Retention(AnnotationRetention.BINARY)
annotation class ColorInt

@Retention(AnnotationRetention.BINARY)
annotation class ColorRes

@Retention(AnnotationRetention.BINARY)
annotation class IdRes

@Retention(AnnotationRetention.BINARY)
annotation class MainThread

@Retention(AnnotationRetention.BINARY)
annotation class Keep
