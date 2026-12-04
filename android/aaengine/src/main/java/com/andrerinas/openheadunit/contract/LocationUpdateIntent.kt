package com.andrerinas.openheadunit.contract

import android.content.Intent
import android.location.Location
import android.location.LocationManager

/**
 * Trecho de contract/HeadUnitIntent.kt do OHU 388a2a2f (módulo `contract`, algavris 2016; AGPL-3.0).
 * Alterado no 308 OS (ADR-016): só LocationUpdateIntent foi mantida (GpsLocation -> NightModeManager, uso interno do processo :aa).
 * Foram omitidas KeyIntent, MediaKeyIntent, ProjectionActivityRequest (virou AaSessionListener.onProjectionRequested),
 * NavigationUpdateIntent (virou AaSessionListener.onNavigationUpdate), HeadUnitCommand e SessionStateIntent.
 */
object HeadUnit {
    const val packageName = "com.andrerinas.headunitrevived"
}

class LocationUpdateIntent(location: Location): Intent(action) {
    init {
        putExtra(LocationManager.KEY_LOCATION_CHANGED, location)
    }

    companion object {
        const val action = "${HeadUnit.packageName}.LOCATION_UPDATE"

        fun extractLocation(intent: Intent): Location {
            return intent.getParcelableExtra(LocationManager.KEY_LOCATION_CHANGED)!!
        }
    }
}
