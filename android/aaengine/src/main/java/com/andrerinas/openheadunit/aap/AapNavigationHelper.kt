package com.andrerinas.openheadunit.aap

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import com.andrerinas.openheadunit.R
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus
import java.util.Date
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus.NextTurnDetail.NextEvent as LegacyNextEvent
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus.NextTurnDetail.Side as LegacySide

class AapNavigationHelper(
    private val context: Context,
    /** The apps the user named in Settings; see [NavigationUpdateSharePolicy]. */
    private val sharePackages: () -> Set<String> = { emptySet() },
    private val onNavigationUpdate: ((NightOverlayState.Navigation?) -> Unit)? = null
) {
    data class TimedMessage<T>(
        val payload: T,
        val updatedAtElapsedRealtimeMs: Long
    )

    data class NavigationSnapshot(
        var clusterStatus: TimedMessage<NavigationStatus.NavigationClusterStatus>? = null,
        @Deprecated(
            message = "This message may be not send by device",
            level = DeprecationLevel.WARNING
        )
        var nextTurnDetail: TimedMessage<NavigationStatus.NextTurnDetail>? = null,
        @Deprecated(
            message = "This message may be not send by device",
            level = DeprecationLevel.WARNING
        )
        var nextTurnDistance: TimedMessage<NavigationStatus.NextTurnDistanceEvent>? = null,
        var navigationState: TimedMessage<NavigationStatus.NavigationState>? = null,
        var currentPosition: TimedMessage<NavigationStatus.NavigationCurrentPosition>? = null,
        /** 308 OS: quando a manobra atual começou (ver [NavManeuverClock]); distância mais velha é da manobra anterior. */
        val maneuverSinceMs: Long = 0L
    )

    private data class FullNavigationMessage(
        val distanceMeters: Int?,
        val timeSeconds: Int?,
        val road: String,
        val currentRoad: String,
        @Deprecated(
            message = "Legacy NextTurnDetail.NextEvent wire value; remove with NavigationUpdateIntent.nextEventType and maneuverTypeToLegacyNextEvent.",
            level = DeprecationLevel.WARNING
        )
        val nextEventType: Int,
        val actionText: String,
        @Deprecated(
            message = "Legacy NextTurnDetail.Side (1/2/3); remove with NavigationUpdateIntent.turnSide and maneuverTypeToLegacyTurnSide.",
            level = DeprecationLevel.WARNING
        )
        val turnSide: Int?,
        val turnNumber: Int?,
        val turnAngle: Int?,
        val nextManeuver: Int?,
        val totalDistanceMeters: Int?,
        val totalTimeSeconds: Long?,
        val estimatedArrival: String?,
        val laneGuidance: String?,
        /** C20: faixas da manobra corrente como códigos compactos (<= 8; 4 bits baixos = direção 0..9; bit 16 = recomendada). */
        val laneCodes: IntArray
    )

    fun nowElapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    @Suppress("DEPRECATION") // Single bridge: legacy nextEventType/turnSide → NavigationUpdateIntent
    fun sendFullNavigationBroadcast(snapshot: NavigationSnapshot, navEventType: Int) {
        val prepared = prepareFullNavigationMessage(snapshot, navEventType)
        onNavigationUpdate?.let { publish ->
            val direction = when (prepared.turnSide) {
                LegacySide.LEFT.number -> context.getString(R.string.night_overlay_left)
                LegacySide.RIGHT.number -> context.getString(R.string.night_overlay_right)
                else -> null
            }
            val maneuver = if (direction == null) prepared.actionText
                else context.getString(R.string.night_overlay_direction, prepared.actionText, direction)
            val isRoundaboutManeuver = prepared.nextManeuver
                ?.let { NavigationStatus.NavigationManeuver.NavigationType.forNumber(it) }
                ?.let(::isRoundaboutManeuverType)
                ?: LegacyNextEvent.forNumber(prepared.nextEventType)?.let(::isRoundaboutLegacyEvent)
                ?: false
            val overlayNavigation = if (prepared.nextEventType != LegacyNextEvent.UNKNOWN.number) {
                NightOverlayState.Navigation(
                    maneuver = maneuver,
                    distanceMeters = prepared.distanceMeters?.takeIf { it >= 0 },
                    timeToManeuverSeconds = prepared.timeSeconds?.takeIf { it >= 0 },
                    road = prepared.road.takeIf { it.isNotBlank() },
                    details = buildManeuverDetails(
                        turnNumber = prepared.turnNumber,
                        turnAngle = prepared.turnAngle,
                        isRoundaboutManeuver = isRoundaboutManeuver
                    ),
                    icon = toOverlayIcon(
                        maneuverType = prepared.nextManeuver?.let {
                            NavigationStatus.NavigationManeuver.NavigationType.forNumber(it)
                        },
                        nextEventType = prepared.nextEventType,
                        turnSide = prepared.turnSide
                    )
                )
            } else {
                null
            }

            publish(
                overlayNavigation
            )
        }
        dispatchRich(snapshot, prepared)
        // Original: broadcast NavigationUpdateIntent a apps de terceiros (NavigationShareControl). Removido; ver AaSessionListener.
    }

    /** 308 OS (v7): manobra tipada para o Shell, do MESMO snapshot já decodificado. Não depende de showNavigationNotifications. */
    @Suppress("DEPRECATION")
    private fun dispatchRich(snapshot: NavigationSnapshot, prepared: FullNavigationMessage) {
        val icon = toOverlayIcon(
            maneuverType = prepared.nextManeuver?.let { NavigationStatus.NavigationManeuver.NavigationType.forNumber(it) },
            nextEventType = prepared.nextEventType,
            turnSide = prepared.turnSide
        )
        val known = prepared.nextEventType != LegacyNextEvent.UNKNOWN.number
        val status = NavRichEvent.status(snapshot.clusterStatus?.payload?.status, known || prepared.road.isNotBlank())
        val stepHasMeters = snapshot.currentPosition?.payload
            ?.let { it.hasStepDistance() && it.stepDistance.hasDistance() && it.stepDistance.distance.hasMeters() } == true
        val distanceAt = (if (stepHasMeters) snapshot.currentPosition?.updatedAtElapsedRealtimeMs
            else snapshot.nextTurnDistance?.updatedAtElapsedRealtimeMs) ?: 0L
        val distance = prepared.distanceMeters?.takeIf { it >= 0 && distanceAt >= snapshot.maneuverSinceMs } ?: -1
        val action = when {
            !known -> ""
            icon == NightOverlayState.NavigationIcon.MERGE -> context.getString(R.string.nav_action_merge)
            else -> prepared.actionText
        }
        val code = NavRichEvent.maneuverCode(icon)
        val exit = if (code == br.os308.aaengine.EngineState.NAV_ROUNDABOUT) prepared.turnNumber?.coerceAtLeast(0) ?: 0 else 0
        br.os308.aaengine.AaHost.dispatch { onNavigationRich(action, distance, prepared.road, code, status, exit) }
        // C20: chegada, distância total e faixas do MESMO snapshot, logo após a manobra tipada — mesma thread do leitor,
        // mesma fila Binder: o Shell recebe na ordem e amarra as faixas à manobra que acabou de chegar.
        br.os308.aaengine.AaHost.dispatch {
            onNavigationTrip(arrivalText(prepared), prepared.totalDistanceMeters ?: -1, prepared.laneCodes)
        }
    }

    fun showNotificationForSnapshot(snapshot: NavigationSnapshot, distanceMeters: Int?) {
        val detail = snapshot.nextTurnDetail?.payload
        val state = snapshot.navigationState?.payload
        val actionFromDetail = detail
            ?.takeIf { it.hasNextTurn() }
            ?.let { nextEventToAction(it.nextTurn) }
        val actionFromState = state?.stepsList?.firstOrNull()
            ?.takeIf { it.hasManeuver() }
            ?.maneuver
            ?.type
            ?.let { maneuverTypeToAction(it) }
        val action = actionFromDetail ?: actionFromState ?: context.getString(R.string.nav_action_unknown)

        val street = NavigationRoadPolicy.maneuverRoad(state, detail) ?: "—"
        showNotification(distanceMeters = distanceMeters, action = action, street = street)
    }

    fun cancelNotification() {
        br.os308.aaengine.AaHost.dispatch { onNavigationEnded() }
    }

    @Suppress("DEPRECATION") // Localized use of deprecated legacy mapping until broadcast API drops NextTurnDetail fields
    private fun prepareFullNavigationMessage(snapshot: NavigationSnapshot, navEventType: Int): FullNavigationMessage {
        val detail = snapshot.nextTurnDetail?.payload
        val turnDistance = snapshot.nextTurnDistance?.payload
        val state = snapshot.navigationState?.payload
        val currentPosition = snapshot.currentPosition?.payload

        val stepDistance = currentPosition?.takeIf { it.hasStepDistance() }?.stepDistance
        val distanceMeters = stepDistance
            ?.takeIf { it.hasDistance() && it.distance.hasMeters() }
            ?.distance
            ?.meters
            ?: turnDistance?.takeIf { it.hasDistanceMeters() }?.distanceMeters?.takeIf { it >= 0 }
        val timeSeconds = stepDistance
            ?.takeIf { it.hasTimeToStepSeconds() }
            ?.timeToStepSeconds
            ?.coerceAtLeast(0L)
            ?.coerceAtMost(Int.MAX_VALUE.toLong())
            ?.toInt()
            ?: turnDistance?.timeToTurnSeconds?.takeIf { it >= 0 }

        val road = NavigationRoadPolicy.maneuverRoad(state, detail).orEmpty()
        val currentRoad = NavigationRoadPolicy.currentRoad(currentPosition).orEmpty()

        val maneuverType = state?.stepsList?.firstOrNull()
            ?.takeIf { it.hasManeuver() }
            ?.maneuver
            ?.takeIf { it.hasType() }
            ?.type

        val nextEventType = detail?.takeIf { it.hasNextTurn() }?.nextTurn?.number
            ?: (maneuverType?.let { maneuverTypeToLegacyNextEvent(it) }
                ?: LegacyNextEvent.UNKNOWN.number)
        val turnSide = detail
            ?.takeIf { it.hasSide() }
            ?.side
            ?.number
            ?: maneuverType?.let { maneuverTypeToLegacyTurnSide(it) }
        val nextManeuver = state?.stepsList?.firstOrNull()?.maneuver?.type?.number
        val turnNumber = (
            state?.stepsList?.firstOrNull()?.maneuver?.roundaboutExitNumber
                ?: detail?.takeIf { it.hasTurnNumber() }?.turnNumber
            )
        val turnAngle = (
            state?.stepsList?.firstOrNull()?.maneuver?.roundaboutExitAngle
                ?: detail?.takeIf { it.hasTurnAngle() }?.turnAngle
            )
        val actionText = state?.stepsList?.firstOrNull()?.maneuver?.type?.let { maneuverTypeToAction(it) }
            ?: detail?.takeIf { it.hasNextTurn() }?.let { nextEventToAction(it.nextTurn) }
            ?: context.getString(R.string.nav_action_unknown)

        val destFirst = currentPosition?.destinationDistancesList?.firstOrNull()
        val totalDistanceMeters = destFirst
            ?.takeIf { it.hasDistance() && it.distance.hasMeters() }
            ?.distance
            ?.meters
            ?.takeIf { it >= 0 }
        val totalTimeSeconds = destFirst
            ?.takeIf { it.hasTimeToArrivalSeconds() }
            ?.timeToArrivalSeconds
            ?.takeIf { it >= 0L }
        val estimatedArrival = destFirst
            ?.takeIf { it.hasEstimatedTimeAtArrival() }
            ?.estimatedTimeAtArrival
            ?.takeIf { it.isNotBlank() }
        val laneGuidance = state?.stepsList?.firstOrNull()?.let(::buildLaneGuidance)
        val laneCodes = buildLaneCodes(state?.stepsList?.firstOrNull())

        return FullNavigationMessage(
            distanceMeters = distanceMeters,
            timeSeconds = timeSeconds,
            road = road,
            currentRoad = currentRoad,
            nextEventType = nextEventType,
            actionText = actionText,
            turnSide = turnSide,
            turnNumber = turnNumber,
            turnAngle = turnAngle,
            nextManeuver = nextManeuver,
            totalDistanceMeters = totalDistanceMeters,
            totalTimeSeconds = totalTimeSeconds,
            estimatedArrival = estimatedArrival,
            laneGuidance = laneGuidance,
            laneCodes = laneCodes
        )
    }

    private fun buildEtaSummary(
        estimatedArrival: String?,
        totalTimeSeconds: Long?,
        totalDistanceMeters: Int?
    ): String? {
        val eta = estimatedArrival?.takeIf { it.isNotBlank() } ?: totalTimeSeconds?.let {
            val clock = DateFormat.getTimeFormat(context)
            clock.format(Date(System.currentTimeMillis() + it * 1000L))
        }
        val duration = totalTimeSeconds?.let(::formatTripDuration)
        val distance = totalDistanceMeters?.let(::formatDistance)
        if (eta == null && duration == null && distance == null) return null
        return context.getString(
            R.string.night_overlay_eta_summary,
            eta ?: "—",
            duration ?: "—",
            distance ?: "—"
        )
    }

    private fun formatTripDuration(totalSeconds: Long): String {
        val minutes = (totalSeconds / 60L).coerceAtLeast(0L)
        val hours = minutes / 60L
        val restMinutes = minutes % 60L
        return if (hours > 0L) {
            context.getString(R.string.night_overlay_duration_hours_minutes, hours, restMinutes)
        } else {
            context.getString(R.string.night_overlay_duration_minutes, restMinutes)
        }
    }

    private fun formatDistance(meters: Int): String = NightOverlayDistance.format(context, meters)

    private fun extractRouteNumber(currentRoad: String, nextRoad: String): String? {
        val roadText = listOf(currentRoad, nextRoad)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val match = Regex("\\b([A-Za-zА-Яа-я]{1,3}[\\s-]?\\d{1,4}[A-Za-zА-Яа-я]?)\\b")
            .find(roadText)
            ?.groupValues
            ?.getOrNull(1)
        return match?.replace("\\s+".toRegex(), " ")
    }

    private fun buildLaneGuidance(step: NavigationStatus.NavigationStep): String? {
        if (step.lanesCount == 0) return null
        val lanes = step.lanesList.mapNotNull { lane ->
            val direction = lane.laneDirectionsList.firstOrNull() ?: return@mapNotNull null
            val token = when (direction.shape) {
                NavigationStatus.NavigationLane.LaneDirection.Shape.STRAIGHT -> "S"
                NavigationStatus.NavigationLane.LaneDirection.Shape.SLIGHT_LEFT -> "SL"
                NavigationStatus.NavigationLane.LaneDirection.Shape.SLIGHT_RIGHT -> "SR"
                NavigationStatus.NavigationLane.LaneDirection.Shape.NORMAL_LEFT -> "L"
                NavigationStatus.NavigationLane.LaneDirection.Shape.NORMAL_RIGHT -> "R"
                NavigationStatus.NavigationLane.LaneDirection.Shape.SHARP_LEFT -> "HL"
                NavigationStatus.NavigationLane.LaneDirection.Shape.SHARP_RIGHT -> "HR"
                NavigationStatus.NavigationLane.LaneDirection.Shape.U_TURN_LEFT -> "UL"
                NavigationStatus.NavigationLane.LaneDirection.Shape.U_TURN_RIGHT -> "UR"
                else -> "?"
            }
            if (direction.isHighlighted) "[$token]" else token
        }
        if (lanes.isEmpty()) return null
        return context.getString(R.string.night_overlay_lanes, lanes.joinToString(" | "))
    }

    /**
     * C20: hora de chegada para o Shell. Primeiro a string que o telefone mandou; senão a derivada do tempo total (dado do
     * próprio telefone, mesma regra do [buildEtaSummary]); "" quando nenhum dos dois existe — o Shell nunca deduz.
     */
    private fun arrivalText(prepared: FullNavigationMessage): String {
        prepared.estimatedArrival?.let { return it }
        return prepared.totalTimeSeconds?.let {
            DateFormat.getTimeFormat(context).format(Date(System.currentTimeMillis() + it * 1000L))
        } ?: ""
    }

    /**
     * C20: faixas da manobra corrente como códigos compactos para o AIDL (onNavigationTrip), na ordem física da via —
     * faixa sem direção vira 0 (neutra), nunca uma direção inventada, e NÃO sai da lista: posição física é informação.
     * Máximo [MAX_TRIP_LANES]; o bit [LANE_RECOMMENDED_BIT] marca a faixa que o telefone destacou.
     */
    private fun buildLaneCodes(step: NavigationStatus.NavigationStep?): IntArray {
        if (step == null || step.lanesCount == 0) return IntArray(0)
        val lanes = step.lanesList
        val out = IntArray(minOf(lanes.size, MAX_TRIP_LANES))
        for (i in out.indices) {
            val direction = lanes[i].laneDirectionsList.firstOrNull()
            val shape = when (direction?.shape) {
                NavigationStatus.NavigationLane.LaneDirection.Shape.STRAIGHT -> 1
                NavigationStatus.NavigationLane.LaneDirection.Shape.SLIGHT_LEFT -> 2
                NavigationStatus.NavigationLane.LaneDirection.Shape.SLIGHT_RIGHT -> 3
                NavigationStatus.NavigationLane.LaneDirection.Shape.NORMAL_LEFT -> 4
                NavigationStatus.NavigationLane.LaneDirection.Shape.NORMAL_RIGHT -> 5
                NavigationStatus.NavigationLane.LaneDirection.Shape.SHARP_LEFT -> 6
                NavigationStatus.NavigationLane.LaneDirection.Shape.SHARP_RIGHT -> 7
                NavigationStatus.NavigationLane.LaneDirection.Shape.U_TURN_LEFT -> 8
                NavigationStatus.NavigationLane.LaneDirection.Shape.U_TURN_RIGHT -> 9
                else -> 0   // UNKNOWN ou faixa sem direção: neutra
            }
            out[i] = shape or (if (direction != null && direction.isHighlighted) LANE_RECOMMENDED_BIT else 0)
        }
        return out
    }

    /** Original: Notification com PendingIntent para a AapProjectionActivity. Aqui: só repassa ao listener do serviço :aa. */
    private fun showNotification(distanceMeters: Int?, action: String, street: String) {
        br.os308.aaengine.AaHost.dispatch { onNavigationUpdate(action, distanceMeters ?: -1, street) }
    }

    private fun nextEventToAction(nextEvent: NavigationStatus.NextTurnDetail.NextEvent): String {
        return when (nextEvent) {
            NavigationStatus.NextTurnDetail.NextEvent.UNKNOWN -> context.getString(R.string.nav_action_unknown)
            NavigationStatus.NextTurnDetail.NextEvent.DEPART -> context.getString(R.string.nav_action_depart)
            NavigationStatus.NextTurnDetail.NextEvent.NAME_CHANGE -> context.getString(R.string.nav_action_name_change)
            NavigationStatus.NextTurnDetail.NextEvent.SLIGHT_TURN -> context.getString(R.string.nav_action_slight_turn)
            NavigationStatus.NextTurnDetail.NextEvent.TURN -> context.getString(R.string.nav_action_turn)
            NavigationStatus.NextTurnDetail.NextEvent.SHARP_TURN -> context.getString(R.string.nav_action_sharp_turn)
            NavigationStatus.NextTurnDetail.NextEvent.U_TURN -> context.getString(R.string.nav_action_uturn)
            NavigationStatus.NextTurnDetail.NextEvent.ON_RAMP -> context.getString(R.string.nav_action_on_ramp)
            NavigationStatus.NextTurnDetail.NextEvent.OFFRAMP -> context.getString(R.string.nav_action_off_ramp)
            NavigationStatus.NextTurnDetail.NextEvent.FORK -> context.getString(R.string.nav_action_merge)
            NavigationStatus.NextTurnDetail.NextEvent.MERGE -> context.getString(R.string.nav_action_merge)
            NavigationStatus.NextTurnDetail.NextEvent.ROUNDABOUT_ENTER -> context.getString(R.string.nav_action_roundabout_enter)
            NavigationStatus.NextTurnDetail.NextEvent.ROUNDABOUT_EXIT -> context.getString(R.string.nav_action_roundabout_exit)
            NavigationStatus.NextTurnDetail.NextEvent.ROUNDABOUT_ENTER_AND_EXIT -> context.getString(R.string.nav_action_roundabout)
            NavigationStatus.NextTurnDetail.NextEvent.STRAIGHT -> context.getString(R.string.nav_action_straight)
            NavigationStatus.NextTurnDetail.NextEvent.FERRY_BOAT -> context.getString(R.string.nav_action_ferry)
            NavigationStatus.NextTurnDetail.NextEvent.FERRY_TRAIN -> context.getString(R.string.nav_action_ferry_train)
            NavigationStatus.NextTurnDetail.NextEvent.DESTINATION -> context.getString(R.string.nav_action_destination)
        }
    }

    private fun buildManeuverDetails(
        turnNumber: Int?,
        turnAngle: Int?,
        isRoundaboutManeuver: Boolean
    ): String? {
        if (!isRoundaboutManeuver) return null
        val parts = mutableListOf<String>()
        turnNumber?.takeIf { it > 0 }?.let {
            parts.add(context.getString(R.string.night_overlay_exit_number, it))
        }
        turnAngle?.takeIf { it > 0 }?.let {
            parts.add(context.getString(R.string.night_overlay_exit_angle, it))
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    private fun isRoundaboutLegacyEvent(event: LegacyNextEvent): Boolean {
        return when (event) {
            LegacyNextEvent.ROUNDABOUT_ENTER,
            LegacyNextEvent.ROUNDABOUT_EXIT,
            LegacyNextEvent.ROUNDABOUT_ENTER_AND_EXIT -> true
            else -> false
        }
    }

    private fun isRoundaboutManeuverType(
        type: NavigationStatus.NavigationManeuver.NavigationType
    ): Boolean {
        return when (type) {
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_EXIT,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE -> true
            else -> false
        }
    }

    private fun toOverlayIcon(
        maneuverType: NavigationStatus.NavigationManeuver.NavigationType?,
        nextEventType: Int,
        turnSide: Int?
    ): NightOverlayState.NavigationIcon? {
        return maneuverType?.let(::overlayIconForManeuverType)
            ?: LegacyNextEvent.forNumber(nextEventType)?.let { overlayIconForLegacyEvent(it, turnSide) }
    }

    private fun overlayIconForManeuverType(
        type: NavigationStatus.NavigationManeuver.NavigationType
    ): NightOverlayState.NavigationIcon? {
        return when (type) {
            NavigationStatus.NavigationManeuver.NavigationType.UNKNOWN,
            NavigationStatus.NavigationManeuver.NavigationType.NAME_CHANGE -> null
            NavigationStatus.NavigationManeuver.NavigationType.DEPART -> NightOverlayState.NavigationIcon.DEPART
            NavigationStatus.NavigationManeuver.NavigationType.KEEP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SLIGHT_LEFT ->
                NightOverlayState.NavigationIcon.TURN_SLIGHT_LEFT
            NavigationStatus.NavigationManeuver.NavigationType.TURN_NORMAL_LEFT ->
                NightOverlayState.NavigationIcon.TURN_LEFT
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SHARP_LEFT ->
                NightOverlayState.NavigationIcon.TURN_SHARP_LEFT
            NavigationStatus.NavigationManeuver.NavigationType.U_TURN_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_U_TURN_LEFT ->
                NightOverlayState.NavigationIcon.U_TURN_LEFT
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SHARP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_NORMAL_LEFT ->
                NightOverlayState.NavigationIcon.RAMP_LEFT
            NavigationStatus.NavigationManeuver.NavigationType.FORK_LEFT ->
                NightOverlayState.NavigationIcon.FORK_LEFT
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_SIDE_UNSPECIFIED ->
                NightOverlayState.NavigationIcon.MERGE
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_EXIT,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE ->
                NightOverlayState.NavigationIcon.ROUNDABOUT
            NavigationStatus.NavigationManeuver.NavigationType.STRAIGHT ->
                NightOverlayState.NavigationIcon.STRAIGHT
            NavigationStatus.NavigationManeuver.NavigationType.KEEP_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SLIGHT_RIGHT ->
                NightOverlayState.NavigationIcon.TURN_SLIGHT_RIGHT
            NavigationStatus.NavigationManeuver.NavigationType.TURN_NORMAL_RIGHT ->
                NightOverlayState.NavigationIcon.TURN_RIGHT
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SHARP_RIGHT ->
                NightOverlayState.NavigationIcon.TURN_SHARP_RIGHT
            NavigationStatus.NavigationManeuver.NavigationType.U_TURN_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_U_TURN_RIGHT ->
                NightOverlayState.NavigationIcon.U_TURN_RIGHT
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_NORMAL_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SHARP_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_NORMAL_RIGHT ->
                NightOverlayState.NavigationIcon.RAMP_RIGHT
            NavigationStatus.NavigationManeuver.NavigationType.FORK_RIGHT ->
                NightOverlayState.NavigationIcon.FORK_RIGHT
            NavigationStatus.NavigationManeuver.NavigationType.FERRY_BOAT ->
                NightOverlayState.NavigationIcon.FERRY_BOAT
            NavigationStatus.NavigationManeuver.NavigationType.FERRY_TRAIN ->
                NightOverlayState.NavigationIcon.FERRY_TRAIN
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_STRAIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_RIGHT ->
                NightOverlayState.NavigationIcon.DESTINATION
        }
    }

    private fun overlayIconForLegacyEvent(
        event: LegacyNextEvent,
        turnSide: Int?
    ): NightOverlayState.NavigationIcon? {
        return when (event) {
            LegacyNextEvent.UNKNOWN,
            LegacyNextEvent.NAME_CHANGE -> null
            LegacyNextEvent.DEPART -> NightOverlayState.NavigationIcon.DEPART
            LegacyNextEvent.STRAIGHT -> NightOverlayState.NavigationIcon.STRAIGHT
            LegacyNextEvent.ROUNDABOUT_ENTER,
            LegacyNextEvent.ROUNDABOUT_EXIT,
            LegacyNextEvent.ROUNDABOUT_ENTER_AND_EXIT -> NightOverlayState.NavigationIcon.ROUNDABOUT
            LegacyNextEvent.FERRY_BOAT -> NightOverlayState.NavigationIcon.FERRY_BOAT
            LegacyNextEvent.FERRY_TRAIN -> NightOverlayState.NavigationIcon.FERRY_TRAIN
            LegacyNextEvent.DESTINATION -> NightOverlayState.NavigationIcon.DESTINATION
            LegacyNextEvent.MERGE -> NightOverlayState.NavigationIcon.MERGE
            LegacyNextEvent.SLIGHT_TURN -> when (turnSide) {
                LegacySide.LEFT.number -> NightOverlayState.NavigationIcon.TURN_SLIGHT_LEFT
                LegacySide.RIGHT.number -> NightOverlayState.NavigationIcon.TURN_SLIGHT_RIGHT
                else -> null
            }
            LegacyNextEvent.TURN -> when (turnSide) {
                LegacySide.LEFT.number -> NightOverlayState.NavigationIcon.TURN_LEFT
                LegacySide.RIGHT.number -> NightOverlayState.NavigationIcon.TURN_RIGHT
                else -> null
            }
            LegacyNextEvent.SHARP_TURN -> when (turnSide) {
                LegacySide.LEFT.number -> NightOverlayState.NavigationIcon.TURN_SHARP_LEFT
                LegacySide.RIGHT.number -> NightOverlayState.NavigationIcon.TURN_SHARP_RIGHT
                else -> null
            }
            LegacyNextEvent.U_TURN -> when (turnSide) {
                LegacySide.LEFT.number -> NightOverlayState.NavigationIcon.U_TURN_LEFT
                LegacySide.RIGHT.number -> NightOverlayState.NavigationIcon.U_TURN_RIGHT
                else -> null
            }
            LegacyNextEvent.ON_RAMP,
            LegacyNextEvent.OFFRAMP -> when (turnSide) {
                LegacySide.LEFT.number -> NightOverlayState.NavigationIcon.RAMP_LEFT
                LegacySide.RIGHT.number -> NightOverlayState.NavigationIcon.RAMP_RIGHT
                else -> null
            }
            LegacyNextEvent.FORK -> when (turnSide) {
                LegacySide.LEFT.number -> NightOverlayState.NavigationIcon.FORK_LEFT
                LegacySide.RIGHT.number -> NightOverlayState.NavigationIcon.FORK_RIGHT
                else -> null
            }
        }
    }

    /**
     * Maps instrument-cluster [NavigationManeuver.NavigationType] to legacy broadcast
     * [NextTurnDetail.NextEvent] wire values expected by external consumers.
     */
    @Deprecated(
        message = "Remove together with FullNavigationMessage.nextEventType and NavigationUpdateIntent.nextEventType.",
        level = DeprecationLevel.WARNING
    )
    private fun maneuverTypeToLegacyNextEvent(
        type: NavigationStatus.NavigationManeuver.NavigationType
    ): Int {
        return when (type) {
            NavigationStatus.NavigationManeuver.NavigationType.UNKNOWN -> LegacyNextEvent.UNKNOWN.number
            NavigationStatus.NavigationManeuver.NavigationType.DEPART -> LegacyNextEvent.DEPART.number
            NavigationStatus.NavigationManeuver.NavigationType.NAME_CHANGE -> LegacyNextEvent.NAME_CHANGE.number
            NavigationStatus.NavigationManeuver.NavigationType.KEEP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.KEEP_RIGHT -> LegacyNextEvent.STRAIGHT.number
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SLIGHT_RIGHT -> LegacyNextEvent.SLIGHT_TURN.number
            NavigationStatus.NavigationManeuver.NavigationType.TURN_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_NORMAL_RIGHT -> LegacyNextEvent.TURN.number
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SHARP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SHARP_RIGHT -> LegacyNextEvent.SHARP_TURN.number
            NavigationStatus.NavigationManeuver.NavigationType.U_TURN_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.U_TURN_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_U_TURN_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_U_TURN_RIGHT -> LegacyNextEvent.U_TURN.number
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_NORMAL_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SHARP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SHARP_RIGHT -> LegacyNextEvent.ON_RAMP.number
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_NORMAL_RIGHT -> LegacyNextEvent.OFFRAMP.number
            NavigationStatus.NavigationManeuver.NavigationType.FORK_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.FORK_RIGHT -> LegacyNextEvent.FORK.number
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_SIDE_UNSPECIFIED -> LegacyNextEvent.MERGE.number
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER -> LegacyNextEvent.ROUNDABOUT_ENTER.number
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_EXIT -> LegacyNextEvent.ROUNDABOUT_EXIT.number
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE ->
                LegacyNextEvent.ROUNDABOUT_ENTER_AND_EXIT.number
            NavigationStatus.NavigationManeuver.NavigationType.STRAIGHT -> LegacyNextEvent.STRAIGHT.number
            NavigationStatus.NavigationManeuver.NavigationType.FERRY_BOAT -> LegacyNextEvent.FERRY_BOAT.number
            NavigationStatus.NavigationManeuver.NavigationType.FERRY_TRAIN -> LegacyNextEvent.FERRY_TRAIN.number
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_STRAIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_RIGHT -> LegacyNextEvent.DESTINATION.number
        }
    }

    /**
     * Maps [NavigationManeuver.NavigationType] to legacy [NextTurnDetail.Side] (1=LEFT, 2=RIGHT).
     * Returns null when side is not meaningful → [NavigationUpdateIntent] uses UNSPECIFIED (3).
     */
    @Deprecated(
        message = "Remove together with FullNavigationMessage.turnSide and NavigationUpdateIntent.turnSide.",
        level = DeprecationLevel.WARNING
    )
    private fun maneuverTypeToLegacyTurnSide(
        type: NavigationStatus.NavigationManeuver.NavigationType
    ): Int? {
        return when (type) {
            NavigationStatus.NavigationManeuver.NavigationType.KEEP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SHARP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.U_TURN_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SHARP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_U_TURN_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.FORK_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_LEFT -> LegacySide.LEFT.number

            NavigationStatus.NavigationManeuver.NavigationType.KEEP_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_NORMAL_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SHARP_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.U_TURN_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_NORMAL_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SHARP_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_U_TURN_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_NORMAL_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.FORK_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_RIGHT -> LegacySide.RIGHT.number

            else -> null
        }
    }

    private fun maneuverTypeToAction(type: NavigationStatus.NavigationManeuver.NavigationType): String {
        return when (type) {
            NavigationStatus.NavigationManeuver.NavigationType.DEPART -> context.getString(R.string.nav_action_depart)
            NavigationStatus.NavigationManeuver.NavigationType.NAME_CHANGE -> context.getString(R.string.nav_action_name_change)
            NavigationStatus.NavigationManeuver.NavigationType.KEEP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.KEEP_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_NORMAL_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SHARP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.TURN_SHARP_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.U_TURN_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.U_TURN_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_NORMAL_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SHARP_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_SHARP_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_U_TURN_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.ON_RAMP_U_TURN_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_SLIGHT_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_SLIGHT_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_NORMAL_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.OFF_RAMP_NORMAL_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.FORK_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.FORK_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_RIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.MERGE_SIDE_UNSPECIFIED -> context.getString(R.string.nav_action_turn)
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_EXIT,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW,
            NavigationStatus.NavigationManeuver.NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE -> context.getString(R.string.nav_action_roundabout)
            NavigationStatus.NavigationManeuver.NavigationType.STRAIGHT -> context.getString(R.string.nav_action_straight)
            NavigationStatus.NavigationManeuver.NavigationType.FERRY_BOAT -> context.getString(R.string.nav_action_ferry)
            NavigationStatus.NavigationManeuver.NavigationType.FERRY_TRAIN -> context.getString(R.string.nav_action_ferry_train)
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_STRAIGHT,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_LEFT,
            NavigationStatus.NavigationManeuver.NavigationType.DESTINATION_RIGHT -> context.getString(R.string.nav_action_destination)
            NavigationStatus.NavigationManeuver.NavigationType.UNKNOWN -> context.getString(R.string.nav_action_unknown)
        }
    }

    companion object {
        /** Original: criava o canal de notificação da navegação. No :aa quem notifica é o serviço do 308 OS. */
        @Suppress("UNUSED_PARAMETER")
        fun createNotificationChannel(context: Context) {
        }

        /** C20: teto de faixas por via no contrato onNavigationTrip (o Shell espelha em NavigationUiPolicy.LaneStripModel). */
        private const val MAX_TRIP_LANES = 8
        /** C20: bit que marca a faixa recomendada no código compacto (direção ocupa só os 4 bits baixos). */
        private const val LANE_RECOMMENDED_BIT = 0x10
    }
}
