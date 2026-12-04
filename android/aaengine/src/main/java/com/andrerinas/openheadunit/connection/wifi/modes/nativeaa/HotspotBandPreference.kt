package com.andrerinas.openheadunit.connection.wifi.modes.nativeaa

/**
 * Extraído de SoftApBandPolicy.kt do OHU 388a2a2f (resto do arquivo, SoftAp/Wi-Fi, excluído: ADR-016).
 * Mantido só porque NarrowBandProfilePolicy o referencia.
 */
enum class HotspotBandPreference {
    AUTO,
    FORCE_5GHZ,
    FORCE_2_4GHZ
}
