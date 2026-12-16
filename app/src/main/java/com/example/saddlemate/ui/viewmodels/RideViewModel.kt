package com.example.saddlemate.ui.viewmodels

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.saddlemate.data.local.RideEventEntity
import com.example.saddlemate.data.mock.MockData
import com.example.saddlemate.data.mock.RouteCatalog
import com.example.saddlemate.data.repository.CompletedRide
import com.example.saddlemate.data.repository.RideRepository
import com.example.saddlemate.data.repository.RideStore
import com.example.saddlemate.domain.AudioMode
import com.example.saddlemate.domain.CalorieEstimate
import com.example.saddlemate.domain.CalorieCalculator
import com.example.saddlemate.domain.CanterStretch
import com.example.saddlemate.domain.CanterStretchDetector
import com.example.saddlemate.domain.FallAlarm
import com.example.saddlemate.domain.FallDetector
import com.example.saddlemate.domain.Gait
import com.example.saddlemate.domain.GaitSymmetryTracker
import com.example.saddlemate.domain.GeoPoint
import com.example.saddlemate.aicompanion.CompanionAction
import com.example.saddlemate.aicompanion.CompanionEntitlement
import com.example.saddlemate.aicompanion.CompanionTurn
import com.example.saddlemate.aicompanion.RideAiCompanionEngine
import com.example.saddlemate.aicompanion.RideCompanionContext
import com.example.saddlemate.aicompanion.TranscriptPolisher
import com.example.saddlemate.data.remote.CommunityRouteItem
import com.example.saddlemate.data.remote.FirebaseSyncClient
import com.example.saddlemate.data.remote.LiveWeatherClient
import com.example.saddlemate.data.remote.NearbyTrailLoader
import com.example.saddlemate.domain.HazardMarker
import com.example.saddlemate.domain.HazardRadarEngine
import com.example.saddlemate.domain.HazardType
import com.example.saddlemate.domain.HomeStable
import com.example.saddlemate.domain.Horse
import com.example.saddlemate.domain.PinClassifier
import com.example.saddlemate.domain.RegionGeo
import com.example.saddlemate.domain.RegionalTrail
import com.example.saddlemate.store.RegionCacheStore
import com.example.saddlemate.domain.RadarAlert
import com.example.saddlemate.domain.RideAnalysis
import com.example.saddlemate.domain.RelativeSide
import com.example.saddlemate.domain.SurfaceLoadTracker
import com.example.saddlemate.domain.TelemetryEngine
import com.example.saddlemate.domain.VitalMonitor
import com.example.saddlemate.domain.VoiceQaRouter
import com.example.saddlemate.domain.WelfareEngine
import com.example.saddlemate.domain.WelfareReport
import com.example.saddlemate.domain.NavigationGuidance
import com.example.saddlemate.domain.PinProximity
import com.example.saddlemate.domain.outputForAlert
import com.example.saddlemate.sensors.AlertFeedback
import com.example.saddlemate.sensors.BleHrState
import com.example.saddlemate.sensors.ImpactSensor
import com.example.saddlemate.sensors.RideService
import com.example.saddlemate.sensors.LocationSource
import com.example.saddlemate.sensors.SensorBridgeBLE
import com.example.saddlemate.store.RideSettings
import kotlinx.coroutines.delay
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CockpitState(
    val running: Boolean = false,
    /** True while the rider prepared the ride (saddle/warm-up standby) or paused measurement. */
    val paused: Boolean = false,
    val elapsedSec: Int = 0,
    val distanceMeters: Double = 0.0,
    val currentSpeedKmh: Double = 0.0,
    val gait: Gait = Gait.STANDSTILL,
    val radar: List<RadarAlert> = emptyList(),
    val welfare: WelfareReport? = null,
    val horse: Horse? = null,
    val audioMode: AudioMode = AudioMode.FULL_COPILOT,
    val lastSummary: RideAnalysis? = null,
    val lastRideId: String? = null,
    /** A stored/generated/catalog route shown on the map, or null when none is shown. */
    val shownRideId: String? = null,
    val shownRouteName: String? = null,
    /** Whether the route overlay on the map is currently hidden (so a single tap brings it back). */
    val routeHidden: Boolean = false,
    /** The track of the chosen ride, drawn as a dashed route (no speed colours). */
    val shownTrack: List<GeoPoint> = emptyList(),
    /** The route the rider started as navigation target. Null when none. */
    val navRouteId: String? = null,
    /** Short navigation line shown on the map: remaining distance, next turn, off-route. */
    val navHint: String? = null,
    /** Points of the current ride, shown as the coloured trail on the map. */
    val trail: List<GeoPoint> = emptyList(),
    /** Each hazard announced during this ride, once. Shown as markers on the map. */
    val radarEvents: List<RadarEvent> = emptyList(),
    /** Progress along the route, 0..1. */
    val routeProgress: Double = 0.0,
    /** Route chosen for the next (or current) ride. */
    val selectedRouteId: String = RouteCatalog.default.id,
    /** Own position from GPS, shown as a blue dot on the map. Null until the first fix. */
    val ownPosition: GeoPoint? = null,
    /** Route length in metres, for the progress text. */
    val routeLengthMeters: Double = 0.0,
    /** Estimated calories spent in the current/last ride. */
    val calories: CalorieEstimate = CalorieEstimate(0, 0),
    /** Short status banner on the cockpit (e.g. "Ritt gestartet"). */
    val bannerMessage: String? = null,
    /** Warm-up walk progress (0..1) and cool-down minutes needed after fast work. */
    val warmupMinutes: Double = 0.0,
    val requiredWarmupMinutes: Double = 10.0,
    val cooldownNeededMinutes: Double = 0.0,
    /** Live trot symmetry percentage from IMU (100% = even). */
    val trotSymmetryPct: Double = 100.0,
    /** Surface load warning (e.g. fast trot on asphalt). */
    val surfaceWarning: String? = null,
    /** Detected >= 250 m canter stretches ready for 1-tap saving after the ride. */
    val detectedCanterStretches: List<CanterStretch> = emptyList(),
    /** Whether the current ride is running via the indoor Demo Ride Simulator. */
    val isSimulating: Boolean = false,
    /** Fall detection countdown state & seconds left (Dummy SOS). */
    val fallState: FallAlarm.State = FallAlarm.State.IDLE,
    val fallRemainingSec: Int = 0,
    val fallMessage: String? = null,
    val fallVoiceListening: Boolean = false,
    /** Last spoken Q&A answer for the rider. */
    val lastQaAnswer: String? = null,
    /** Live BLE heart rate state and Vet-Gate recovery reading. */
    val bleHr: BleHrState = BleHrState(),
    val avgHorseHrBpm: Int = 0,
    val maxHorseHrBpm: Int = 0,
    val recoveryHr2MinBpm: Int = 0,
    /** Conversational AI Riding Companion state (Premium module `:ai-companion`). */
    val companionTurns: List<CompanionTurn> = emptyList(),
    val companionPendingAction: CompanionAction? = null,
    val companionAttachedPhoto: android.graphics.Bitmap? = null,
    val companionListening: Boolean = false,
    val companionThinking: Boolean = false,
    /** Dynamic region & Home Stable offline pack state. */
    val homeStable: HomeStable? = null,
    val isAtHomeRegion: Boolean = true,
    val regionalTrails: List<RegionalTrail> = emptyList(),
    val regionalCommunityRoutes: List<CommunityRouteItem> = emptyList(),
    val regionalCommunityPins: List<RideEventEntity> = emptyList(),
    val regionalLoading: Boolean = false,
    val regionalStatusLabel: String? = null,
    val regionStartupPrompt: RegionStartupPrompt? = null,
)

/** One-time startup confirmation dialog for loading/updating regional trails & community pins. */
sealed class RegionStartupPrompt {
    abstract val center: GeoPoint
    abstract val title: String
    abstract val message: String

    /** First time at Home Stable or no Home Stable set yet. */
    data class InitialHomeSetup(
        override val center: GeoPoint,
        val hasHomeStable: Boolean,
    ) : RegionStartupPrompt() {
        override val title: String = "Umgebung laden"
        override val message: String = if (hasHomeStable) {
            "Soll SaddleMate Wanderwege, Reitwege & Community-Pins im 30-km-Umkreis deines Heimat-Stalls laden?"
        } else {
            "Möchtest du deinen aktuellen Standort als Heimat-Stall speichern und die Reit-/Wanderwege & Pins im 30-km-Umkreis laden?"
        }
    }

    /** Back at Home Stable, and other riders added/updated routes or pins since the last offline pack. */
    data class HomeUpdateAvailable(
        override val center: GeoPoint,
        val newRoutesCount: Int,
        val newPinsCount: Int,
    ) : RegionStartupPrompt() {
        override val title: String = "Neue Daten am Heimat-Stall"
        override val message: String =
            "Andere Reiter haben neue Strecken oder Pins in deiner Umgebung gespeichert ($newRoutesCount Routen, $newPinsCount Pins). Möchtest du dein Offline-Paket aktualisieren?"
    }

    /** Rider travelled away (> 20 km from Home Stable) to a new region. */
    data class AwayRegionDetected(
        override val center: GeoPoint,
        val distanceFromHomeKm: Int,
    ) : RegionStartupPrompt() {
        override val title: String = "Neuer Standort (${distanceFromHomeKm} km vom Stall)"
        override val message: String =
            "Du bist gerade unterwegs! Sollen Wander-/Reitwege und Pins dieser Umgebung geladen werden? Du kannst wählen, ob sie nur temporär geladen oder auch offline gespeichert werden (deine eigenen Ritte bleiben immer erhalten)."
    }
}

/** A hazard that triggered the radar during the ride, with where and when it happened. */
data class RadarEvent(
    val hazard: HazardMarker,
    val position: GeoPoint,
    val side: RelativeSide,
    val distanceMeters: Double,
)

@HiltViewModel
class RideViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: RideRepository,
    private val rideStore: RideStore,
    private val settings: RideSettings,
    private val telemetry: TelemetryEngine,
    private val radar: HazardRadarEngine,
    private val welfareEngine: WelfareEngine,
    private val feedback: AlertFeedback,
    private val locationSource: LocationSource,
    private val impactSensor: ImpactSensor,
    private val bleSensor: SensorBridgeBLE,
    private val aiCompanion: RideAiCompanionEngine,
    val companionEntitlement: CompanionEntitlement,
    private val firebaseSync: FirebaseSyncClient,
    private val regionCache: RegionCacheStore,
    private val weatherClient: LiveWeatherClient,
) : ViewModel() {

    private val _state = MutableStateFlow(CockpitState())
    val state: StateFlow<CockpitState> = _state.asStateFlow()

    private val regionalPinsFlow = MutableStateFlow<List<RideEventEntity>>(emptyList())

    /** Map marks shown on the map: horse's notes, local voice pins, and active-region community pins (30 km). */
    val marks: StateFlow<List<RideEventEntity>> = combine(
        settings.activeHorseId.flatMapLatest { id -> repository.observeNotes(id ?: MockData.horses.first().id) },
        repository.observeVoicePins(),
        regionalPinsFlow,
        settings.hiddenPinKeys,
    ) { notes, localPins, regionPins, hidden ->
        val base = notes + localPins
        val baseTimes = base.map { it.timeMillis }.toSet()
        val extraRegion = regionPins.filterNot { p ->
            p.timeMillis in baseTimes || "${p.timeMillis}|${p.label}" in hidden
        }
        base + extraRegion
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var job: Job? = null
    private var sensorJob: Job? = null
    private var fallTimerJob: Job? = null
    private val navCoach = NavigationGuidance.Coach()
    private val fallDetector = FallDetector()
    private val fallAlarm = FallAlarm(countdownSec = 30)
    private val symmetryTracker = GaitSymmetryTracker()
    private val hrSamples = mutableListOf<Int>()
    private val track = mutableListOf<GeoPoint>()
    private val rideFallEvents = mutableListOf<RideEventEntity>()
    private var rideStart = 0L
    private var warmupMs = 0L
    private var hasStartedFastWork = false
    private var cooldownDebtMs = 0L
    private var lastSurfaceWarnAtMs = 0L
    private var headingDeg = 0.0
    private val spokenAlerts = mutableSetOf<String>()
    /** Voice pins of the horse, loaded at ride start. Spoken once each when the rider is near. */
    private var voicePins: List<PinProximity.Pin> = emptyList()
    private val spokenPins = mutableSetOf<String>()
    private var routeLength = 0.0
    private var currentRideId: String? = null

    private var startupRegionChecked = false
    private var locationJob: Job? = null

    init {
        // Load any saved Home Stable & cached offline region immediately so the app opens fast offline.
        val savedHome = settings.homeStable.value
        val cachedHomePack = regionCache.loadHomePack()
        if (savedHome != null || cachedHomePack != null) {
            if (cachedHomePack != null) {
                regionalPinsFlow.value = cachedHomePack.communityPins
            }
            _state.value = _state.value.copy(
                homeStable = savedHome,
                regionalTrails = cachedHomePack?.trails.orEmpty(),
                regionalCommunityRoutes = cachedHomePack?.communityRoutes.orEmpty(),
                regionalCommunityPins = cachedHomePack?.communityPins.orEmpty(),
                regionalStatusLabel = if (cachedHomePack != null) {
                    "Heimat-Stall Offline-Paket aktiv (${cachedHomePack.trails.size} Wege)"
                } else null,
            )
        }

        // Ensure horses are seeded, keep the active horse in CockpitState in sync,
        // and restore the remembered route + audio mode across app restarts.
        viewModelScope.launch {
            repository.seedIfEmpty()
            if (settings.activeHorseId.value == null) {
                settings.selectHorse(MockData.horses.first().id)
            }
        }
        viewModelScope.launch {
            settings.homeStable.collect { home ->
                _state.value = _state.value.copy(homeStable = home)
            }
        }
        viewModelScope.launch {
            settings.activeHorseId.collect { id ->
                val targetId = id ?: MockData.horses.first().id
                val horse = repository.horse(targetId) ?: MockData.horses.firstOrNull { it.id == targetId }
                if (horse != null && !_state.value.running) {
                    _state.value = _state.value.copy(horse = horse)
                }
            }
        }
        viewModelScope.launch {
            settings.selectedRouteId.collect { savedId ->
                val info = savedId?.let { RouteCatalog.byId(it) } ?: RouteCatalog.default
                val len = RouteCatalog.lengthMeters(repository.route(info.id))
                if (!_state.value.running) {
                    _state.value = _state.value.copy(selectedRouteId = info.id, routeLengthMeters = len)
                }
            }
        }
        viewModelScope.launch {
            settings.audioMode.collect { mode ->
                _state.value = _state.value.copy(audioMode = mode)
            }
        }
        viewModelScope.launch {
            bleSensor.state.collect { ble ->
                val bpm = ble.bpm
                if (bpm != null && bpm > 0 && _state.value.running) {
                    hrSamples += bpm
                }
                val (avg, max) = VitalMonitor.stats(hrSamples)
                _state.value = _state.value.copy(
                    bleHr = ble,
                    avgHorseHrBpm = avg,
                    maxHorseHrBpm = max,
                )
            }
        }
    }

    fun selectHorse(id: String?) = settings.selectHorse(id)

    @Volatile
    private var liveTemperatureC: Double? = null

    /** Own position for the map, independent of a ride. Needs the location permission. */
    fun trackOwnPosition() {
        if (locationJob?.isActive == true) return
        locationJob = viewModelScope.launch {
            locationSource.fixes().collect { p ->
                _state.value = _state.value.copy(ownPosition = p)
                navigate(p)
                if (!startupRegionChecked) {
                    startupRegionChecked = true
                    viewModelScope.launch {
                        weatherClient.fetchCurrent(p.lat, p.lon)
                            .onSuccess { liveTemperatureC = it.temperatureC }
                    }
                    evaluateRegionOnStartup(p)
                }
            }
        }
    }

    /**
     * Runs ONCE per app start after GPS lock:
     * - If back at Home Stable: clears any temporary away-trip caches (own rides untouched!),
     *   loads the saved Home Stable offline pack, and silently checks if other riders added
     *   something new -> only prompts if there is actually an update.
     * - If > 20 km away from Home Stable: asks whether to load temporary or offline-saved
     *   trails/community data for this trip.
     * - If no Home Stable / no pack yet: asks once whether to set Home Stable & load data.
     */
    private suspend fun evaluateRegionOnStartup(pos: GeoPoint) {
        val home = settings.homeStable.value
        val homePack = regionCache.loadHomePack()

        if (home == null) {
            _state.value = _state.value.copy(
                isAtHomeRegion = true,
                regionStartupPrompt = RegionStartupPrompt.InitialHomeSetup(pos, hasHomeStable = false),
            )
            return
        }

        val distFromHomeKm = RegionGeo.distanceKm(pos.lat, pos.lon, home.lat, home.lon)
        if (distFromHomeKm <= RegionGeo.HOME_RADIUS_KM) {
            // Back at Home Stable: delete temporary away-trip trails/routes (own rides in Room are untouched!)
            regionCache.clearTemporaryAwayData()
            if (homePack != null && regionCache.hasHomePackFor(home)) {
                regionalPinsFlow.value = homePack.communityPins
                _state.value = _state.value.copy(
                    isAtHomeRegion = true,
                    regionalTrails = homePack.trails,
                    regionalCommunityRoutes = homePack.communityRoutes,
                    regionalCommunityPins = homePack.communityPins,
                    regionalStatusLabel = "Heimat-Stall „${home.name}“ (${homePack.trails.size} Wege offline)",
                )
                // Quietly check Firestore whether other riders added new pins/routes since last save
                val (freshRoutes, freshPins) = firebaseSync.fetchNearbyCommunityData(home.toGeoPoint())
                val freshSig = regionCache.computeCloudSignature(freshRoutes, freshPins)
                if ((freshRoutes.isNotEmpty() || freshPins.isNotEmpty()) && freshSig != homePack.cloudSignature) {
                    _state.value = _state.value.copy(
                        regionStartupPrompt = RegionStartupPrompt.HomeUpdateAvailable(
                            center = home.toGeoPoint(),
                            newRoutesCount = freshRoutes.size,
                            newPinsCount = freshPins.size,
                        ),
                    )
                }
            } else {
                _state.value = _state.value.copy(
                    isAtHomeRegion = true,
                    regionStartupPrompt = RegionStartupPrompt.InitialHomeSetup(home.toGeoPoint(), hasHomeStable = true),
                )
            }
        } else {
            // Rider is away (> 20 km from Home Stable)
            val extraPack = regionCache.loadExtraOfflinePack()
            if (extraPack != null && RegionGeo.distanceKm(pos.lat, pos.lon, extraPack.centerLat, extraPack.centerLon) <= RegionGeo.HOME_RADIUS_KM) {
                regionalPinsFlow.value = extraPack.communityPins
                _state.value = _state.value.copy(
                    isAtHomeRegion = false,
                    regionalTrails = extraPack.trails,
                    regionalCommunityRoutes = extraPack.communityRoutes,
                    regionalCommunityPins = extraPack.communityPins,
                    regionalStatusLabel = "Unterwegs (Offline-Paket aktiv · ${extraPack.trails.size} Wege)",
                )
            } else {
                _state.value = _state.value.copy(
                    isAtHomeRegion = false,
                    regionStartupPrompt = RegionStartupPrompt.AwayRegionDetected(
                        center = pos,
                        distanceFromHomeKm = distFromHomeKm.toInt(),
                    ),
                )
            }
        }
    }

    /** Saves the current GPS position (or given point) as the rider's Home Stable and loads its 30 km offline pack. */
    fun setHomeStableHere(name: String = "Heimat-Stall") {
        val pos = _state.value.ownPosition ?: return
        val stable = HomeStable(name = name.trim().ifBlank { "Heimat-Stall" }, lat = pos.lat, lon = pos.lon)
        settings.saveHomeStable(stable)
        loadRegionData(center = pos, saveOffline = true, asHomePack = true)
    }

    /** Confirms the one-time startup dialog (choosing either offline persistence or temporary-only loading). */
    fun confirmRegionPrompt(saveOffline: Boolean, setAsHomeStable: Boolean = false) {
        val prompt = _state.value.regionStartupPrompt ?: return
        _state.value = _state.value.copy(regionStartupPrompt = null)
        val asHome = setAsHomeStable || prompt is RegionStartupPrompt.InitialHomeSetup || prompt is RegionStartupPrompt.HomeUpdateAvailable
        if (setAsHomeStable && settings.homeStable.value == null) {
            settings.saveHomeStable(HomeStable("Heimat-Stall", prompt.center.lat, prompt.center.lon))
        }
        loadRegionData(center = prompt.center, saveOffline = saveOffline, asHomePack = asHome)
    }

    fun dismissRegionPrompt() {
        _state.value = _state.value.copy(regionStartupPrompt = null)
    }

    /** Manually triggers an update check / reload for the Home Stable or current location. */
    fun refreshRegionManually(saveOffline: Boolean = true) {
        val home = settings.homeStable.value
        val pos = _state.value.ownPosition ?: home?.toGeoPoint() ?: return
        val isHome = home != null && RegionGeo.isNearHome(pos, home)
        loadRegionData(center = if (isHome) home.toGeoPoint() else pos, saveOffline = saveOffline, asHomePack = isHome)
    }

    private fun loadRegionData(center: GeoPoint, saveOffline: Boolean, asHomePack: Boolean) {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                regionalLoading = true,
                regionalStatusLabel = "Lade Wander-/Reitwege & Community-Pins im 30-km-Umkreis…",
            )
            val trails = NearbyTrailLoader.fetchTrailsAround(appContext, center)
            val (routes, pins) = firebaseSync.fetchNearbyCommunityData(center)
            val sig = regionCache.computeCloudSignature(routes, pins)
            val pack = RegionCacheStore.OfflineRegionPack(
                regionCell = RegionGeo.cellFor(center.lat, center.lon),
                centerLat = center.lat,
                centerLon = center.lon,
                updatedAtMillis = System.currentTimeMillis(),
                cloudSignature = sig,
                trails = trails.map { it.copy(offlineSaved = saveOffline) },
                communityRoutes = routes,
                communityPins = pins,
            )

            if (saveOffline) {
                if (asHomePack) {
                    regionCache.saveHomePack(pack)
                } else {
                    regionCache.saveExtraOfflinePack(pack)
                }
            } else {
                regionCache.ephemeralRegionCell = pack.regionCell
                regionCache.ephemeralAwayTrails = trails
                regionCache.ephemeralAwayRoutes = routes
                regionCache.ephemeralAwayPins = pins
            }

            regionalPinsFlow.value = pins
            val modeText = when {
                asHomePack && saveOffline -> "Heimat-Stall offline gespeichert (${trails.size} Wege, ${routes.size} Community-Routen)"
                saveOffline -> "Unterwegs offline gespeichert (${trails.size} Wege, ${routes.size} Community-Routen)"
                else -> "Temporär geladen (wird zuhause gelöscht · ${trails.size} Wege)"
            }
            _state.value = _state.value.copy(
                isAtHomeRegion = asHomePack,
                regionalTrails = pack.trails,
                regionalCommunityRoutes = routes,
                regionalCommunityPins = pins,
                regionalLoading = false,
                regionalStatusLabel = modeText,
            )
        }
    }

    /** Map mark taken by tapping the map: in the running ride, or in the horse's notes otherwise. */
    fun addMapMark(point: GeoPoint, type: String, label: String, note: String) {
        viewModelScope.launch {
            val event = RideEventEntity(
                rideId = "",
                lat = point.lat,
                lon = point.lon,
                timeMillis = point.timeMillis,
                type = type,
                label = label,
                note = note,
                source = "MANUAL",
            )
            // Without a chosen horse the first one is used, so a mark is never lost.
            val horseId = settings.activeHorseId.value ?: MockData.horses.first().id
            repository.addNote(horseId, event)
        }
    }

    /** Starts or stops the ride from the map. Uses the horse and route chosen in the cockpit settings. */
    fun toggleRide() {
        if (_state.value.running) {
            stop()
        } else {
            start(settings.activeHorseId.value ?: MockData.horses.first().id)
        }
    }

    fun setAudioMode(mode: AudioMode) {
        settings.setAudioMode(mode)
        _state.value = _state.value.copy(audioMode = mode)
    }

    /** Chooses the route for the next ride. Ignored while a ride is running. */
    fun selectRoute(routeId: String) {
        if (_state.value.running) return
        val info = RouteCatalog.byId(routeId) ?: return
        val length = RouteCatalog.lengthMeters(repository.route(info.id))
        settings.selectRoute(info.id)
        _state.value = _state.value.copy(selectedRouteId = info.id, routeLengthMeters = length)
    }

    /**
     * Starts a ride. Pass [startPaused] = true to prepare everything before mounting (pause/standby);
     * GPS measurement and distance counting begin only once [resumeRide] is tapped.
     */
    fun start(horseId: String, startPaused: Boolean = false) {
        if (job?.isActive == true) return
        viewModelScope.launch {
            val horse = repository.horse(horseId) ?: return@launch
            feedback.init()
            track.clear()
            rideFallEvents.clear()
            spokenAlerts.clear()
            spokenPins.clear()
            hrSamples.clear()
            symmetryTracker.reset()
            fallDetector.reset()
            fallAlarm.reset()
            voicePins = repository.voicePins()
            announce(if (startPaused) "Ritt vorbereitet – pausiert bis zum Losreiten" else "Ritt gestartet")
            rideStart = System.currentTimeMillis()
            warmupMs = 0L
            hasStartedFastWork = false
            cooldownDebtMs = 0L
            val routeId = _state.value.selectedRouteId
            val activeRoutePts = if (_state.value.shownTrack.size >= 2) {
                _state.value.shownTrack
            } else {
                repository.route(routeId)
            }
            routeLength = RouteCatalog.lengthMeters(activeRoutePts)
            val reqWarmup = if (horse.isYoung) 15.0 else 10.0
            _state.value = CockpitState(
                running = true,
                paused = startPaused,
                horse = horse,
                audioMode = settings.audioMode.value,
                selectedRouteId = routeId,
                routeLengthMeters = routeLength,
                requiredWarmupMinutes = reqWarmup,
                shownRideId = _state.value.shownRideId,
                shownRouteName = _state.value.shownRouteName,
                routeHidden = _state.value.routeHidden,
                shownTrack = _state.value.shownTrack,
                navRouteId = _state.value.navRouteId,
                navHint = _state.value.navHint,
                ownPosition = _state.value.ownPosition,
                bleHr = _state.value.bleHr,
                bannerMessage = if (startPaused) "Bereit (Pausiert) – tippe „Messung starten“ beim Losreiten" else "Ritt gestartet",
            )
            val newId = UUID.randomUUID().toString()
            currentRideId = newId
            rideStore.begin(newId, horse.id, System.currentTimeMillis())
            rideStore.paused = startPaused
            ContextCompat.startForegroundService(appContext, Intent(appContext, RideService::class.java))
            startMotionMonitoring()
            job = viewModelScope.launch { runRide(horse) }
        }
    }

    /** Pauses GPS distance/track measurement without ending the ride (e.g. gate, break, or preparing). */
    fun pauseRide() {
        if (!_state.value.running || _state.value.paused) return
        rideStore.paused = true
        _state.value = _state.value.copy(
            paused = true,
            currentSpeedKmh = 0.0,
            gait = Gait.STANDSTILL,
            bannerMessage = "Messung pausiert",
        )
        announce("Messung pausiert")
    }

    /** Starts or resumes GPS distance/track measurement after preparing or pausing. */
    fun resumeRide() {
        if (!_state.value.running || !_state.value.paused) return
        rideStore.paused = false
        _state.value = _state.value.copy(
            paused = false,
            bannerMessage = "Messung läuft",
        )
        announce("Messung gestartet")
    }

    fun togglePause() {
        if (_state.value.paused) resumeRide() else pauseRide()
    }

    /**
     * Starts an accelerated indoor Demo Ride Simulator along the selected route so every display,
     * gait transition (walk -> trot -> canter -> walk), hazard radar, and welfare check can be
     * verified indoors without a horse.
     */
    fun startDemoSimulation() {
        if (job?.isActive == true) return
        viewModelScope.launch {
            val horseId = settings.activeHorseId.value ?: MockData.horses.first().id
            val horse = repository.horse(horseId) ?: return@launch
            feedback.init()
            track.clear()
            spokenAlerts.clear()
            spokenPins.clear()
            hrSamples.clear()
            symmetryTracker.reset()
            fallDetector.reset()
            fallAlarm.reset()
            voicePins = repository.voicePins()
            announce("Demo-Ritt gestartet")
            rideStart = System.currentTimeMillis()
            warmupMs = 0L
            hasStartedFastWork = false
            cooldownDebtMs = 0L
            val routeId = _state.value.selectedRouteId
            val routePts = if (_state.value.shownTrack.size >= 2) {
                _state.value.shownTrack
            } else {
                repository.route(routeId)
            }
            routeLength = RouteCatalog.lengthMeters(routePts)
            val reqWarmup = if (horse.isYoung) 15.0 else 10.0
            _state.value = CockpitState(
                running = true,
                isSimulating = true,
                horse = horse,
                audioMode = settings.audioMode.value,
                selectedRouteId = routeId,
                routeLengthMeters = routeLength,
                requiredWarmupMinutes = reqWarmup,
                shownRideId = _state.value.shownRideId,
                shownRouteName = _state.value.shownRouteName,
                routeHidden = _state.value.routeHidden,
                shownTrack = _state.value.shownTrack,
                navRouteId = _state.value.navRouteId,
                navHint = _state.value.navHint,
                ownPosition = routePts.firstOrNull(),
                bleHr = _state.value.bleHr,
                bannerMessage = "Demo-Ritt läuft (Schritt → Trab → Galopp)",
            )
            val newId = UUID.randomUUID().toString()
            currentRideId = newId
            rideStore.begin(newId, horse.id, rideStart)
            job = viewModelScope.launch { runDemoSimulation(horse, routePts) }
        }
    }

    private suspend fun runDemoSimulation(horse: Horse, routePts: List<GeoPoint>) {
        if (routePts.size < 2) return
        var simTime = rideStart
        var elapsedSec = 0
        // Simulate 60 steps along the route: walk (0..18), trot (19..38), canter (39..50), cooldown walk (51..59)
        val totalSteps = 60
        for (step in 0 until totalSteps) {
            if (!(_state.value.running)) break
            val share = step.toDouble() / (totalSteps - 1)
            val base = RouteCatalog.pointAtShare(routePts, share)
            // Adjust timestamp delta to yield realistic walk (~5.5 km/h), trot (~11 km/h), canter (~20 km/h)
            val targetSpeedMps = when {
                step < 18 -> 1.5
                step < 38 -> 3.1
                step < 50 -> 5.6
                else -> 1.6
            }
            if (step > 0) {
                val prev = track.last()
                val dist = telemetry.distanceMeters(prev, base).coerceAtLeast(1.5)
                val dtMs = ((dist / targetSpeedMps) * 1000.0).toLong().coerceIn(500L, 60_000L)
                simTime += dtMs
                elapsedSec += (dtMs / 1000L).toInt().coerceAtLeast(1)
            }
            val pt = base.copy(timeMillis = simTime)
            rideStore.appendSample(pt)
            _state.value = _state.value.copy(ownPosition = pt)
            navigate(pt)
            processPoint(pt, horse, elapsedSec)
            delay(450L)
        }
    }

    /**
     * Triggers the 30-second Fall Alarm countdown and records the fall point as an event on the
     * ride track & map. If the rider cancels (by tap or voice), the fall remains documented as
     * "entschärft" and the ride continues seamlessly.
     */
    fun triggerFallAlert(fromTestButton: Boolean = false) {
        if (fallAlarm.currentState == FallAlarm.State.COUNTING) return
        val now = System.currentTimeMillis()
        fallAlarm.start(now)
        val pos = _state.value.trail.lastOrNull() ?: _state.value.ownPosition
        if (pos != null) {
            val fallEvent = RideEventEntity(
                rideId = currentRideId ?: "",
                lat = pos.lat,
                lon = pos.lon,
                timeMillis = now,
                type = "NOTE",
                label = if (fromTestButton) "Sturz-Test ausgelöst" else "Reitunfall / Sturz erkannt",
                note = "Countdown gestartet",
                source = "AUTO",
            )
            rideFallEvents += fallEvent
            // Also show on the map immediately as a tracked incident marker
            val fallHazard = HazardMarker(
                id = "fall-$now",
                location = pos,
                type = HazardType.LOOSE_HORSE,
                label = fallEvent.label,
            )
            _state.value = _state.value.copy(
                radarEvents = _state.value.radarEvents + RadarEvent(fallHazard, pos, RelativeSide.AHEAD, 0.0),
            )
        }
        val msg = if (fromTestButton) {
            "Sturz-Test! 30 Sekunden Countdown – sage Alles gut oder tippe Abbrechen."
        } else {
            "Sturz erkannt! Sage Alles gut oder tippe Abbrechen!"
        }
        announce(msg)
        _state.value = _state.value.copy(
            fallState = fallAlarm.currentState,
            fallRemainingSec = fallAlarm.remainingSec(now),
            fallMessage = null,
        )
        fallTimerJob?.cancel()
        fallTimerJob = viewModelScope.launch {
            while (fallAlarm.currentState == FallAlarm.State.COUNTING) {
                delay(500L)
                val t = System.currentTimeMillis()
                val expired = fallAlarm.tick(t)
                if (expired) {
                    val contact = settings.emergencyContact.value
                    val target = if (contact.first.isNotBlank()) "${contact.first} (${contact.second})" else "Notfallkontakt"
                    val dummyNote = "DUMMY-SOS ausgelöst: Standort-SMS an $target simuliert (kein echter Notruf)."
                    announce("Dummy-Notruf ausgelöst.")
                    _state.value = _state.value.copy(
                        fallState = FallAlarm.State.SOS_TRIGGERED,
                        fallRemainingSec = 0,
                        fallMessage = dummyNote,
                        bannerMessage = dummyNote,
                    )
                    break
                } else {
                    _state.value = _state.value.copy(
                        fallState = fallAlarm.currentState,
                        fallRemainingSec = fallAlarm.remainingSec(t),
                    )
                }
            }
        }
    }

    /** Checks spoken text during the fall countdown and cancels the alarm if reassuring keywords were spoken. */
    fun handleFallVoiceTranscript(spoken: String): Boolean {
        val norm = spoken.lowercase()
        val okPhrases = listOf("alles gut", "okay", "ok", "abbrechen", "stopp", "stop", "mir geht es gut", "falsch", "entschärf", "weiter")
        return if (okPhrases.any { norm.contains(it) }) {
            cancelFallAlert(byVoice = true)
            true
        } else {
            false
        }
    }

    fun setFallVoiceListening(listening: Boolean) {
        _state.value = _state.value.copy(fallVoiceListening = listening)
    }

    fun cancelFallAlert(byVoice: Boolean = false) {
        fallTimerJob?.cancel()
        if (fallAlarm.cancel()) {
            val idx = rideFallEvents.lastIndex
            if (idx >= 0) {
                val prev = rideFallEvents[idx]
                rideFallEvents[idx] = prev.copy(
                    label = "Sturz entschärft (${if (byVoice) "per Sprache" else "per Tipp"})",
                    note = "Ritt fortgesetzt",
                )
            }
            announce("Sturzalarm entschärft. Alles gut – Ritt läuft weiter.")
        } else {
            fallAlarm.reset()
        }
        _state.value = _state.value.copy(
            fallState = FallAlarm.State.IDLE,
            fallRemainingSec = 0,
            fallMessage = null,
            fallVoiceListening = false,
            bannerMessage = if (_state.value.running) "Sturz entschärft – Ritt läuft weiter" else "Sturzalarm entschärft",
        )
    }

    fun dismissFallResult() {
        fallAlarm.reset()
        _state.value = _state.value.copy(
            fallState = FallAlarm.State.IDLE,
            fallRemainingSec = 0,
            fallMessage = null,
        )
    }

    /** Answers a rider question hands-free via TTS + banner. */
    fun askRiderQuestion(question: String) {
        val answer = offlineQaAnswer(question)
            ?: "Dazu habe ich noch keine Daten. Frag nach Strecke, Warm-up, Takt oder Gefahr."
        _state.value = _state.value.copy(lastQaAnswer = answer)
        announce(answer)
    }

    /** Attaches or clears a camera/gallery photo to send with the next AI Companion question. */
    fun setCompanionPhoto(photo: android.graphics.Bitmap?) {
        _state.value = _state.value.copy(companionAttachedPhoto = photo)
    }

    /**
     * Conversational AI Riding Companion (`:ai-companion` Premium module).
     * Uses Gemini 3.8 Flash with Google Search Grounding, multimodal photo analysis (e.g. toxic plant check),
     * full horse + live ride context, and touch-confirmed app actions.
     */
    fun askAiCompanion(rawQuestion: String) {
        if (!companionEntitlement.isUnlocked) return
        val photo = _state.value.companionAttachedPhoto
        val cleanQuestion = TranscriptPolisher.polish(rawQuestion)
        if (cleanQuestion.isBlank() && photo == null) return

        val displayQuestion = cleanQuestion.ifBlank { "Foto prüfen (Pflanze / Hinweis)" }
        val riderTurn = CompanionTurn(fromRider = true, text = displayQuestion, attachedPhoto = photo)
        _state.value = _state.value.copy(
            companionTurns = _state.value.companionTurns + riderTurn,
            companionPendingAction = null,
            companionAttachedPhoto = null,
            companionThinking = true,
            companionListening = false,
        )

        viewModelScope.launch {
            val st = _state.value
            val recentRides = runCatching { repository.observeRides().first() }.getOrDefault(emptyList())
                .filterNot { it.id == repository.voicePinRideId }
            val ctx = buildCompanionContext(st, recentRides)
            val offlineHint = if (photo == null) offlineQaAnswer(cleanQuestion) else null
            val reply = aiCompanion.askWithActions(
                riderMessage = cleanQuestion,
                context = ctx,
                photo = photo,
                offlineFallbackAnswer = offlineHint,
            )
            // Enrich destructive delete actions with the real matched ride name/date before asking for touch confirmation
            val resolvedAction = resolveProposedAction(reply.proposedAction, recentRides)
            _state.value = _state.value.copy(
                companionTurns = _state.value.companionTurns + reply.turn,
                companionPendingAction = resolvedAction,
                companionThinking = false,
                lastQaAnswer = reply.turn.text,
            )
            speakMark(reply.turn.text)
        }
    }

    /** Executes a previously proposed AI action after the rider explicitly tapped Confirm. */
    fun confirmAiAction(action: CompanionAction) {
        _state.value = _state.value.copy(companionPendingAction = null)
        viewModelScope.launch {
            val confirmationText: String = when (action) {
                is CompanionAction.AddPin -> {
                    val pos = _state.value.trail.lastOrNull() ?: _state.value.ownPosition
                    if (pos == null) {
                        "Noch kein GPS-Standort verfügbar – bitte kurz warten und Pin erneut setzen."
                    } else {
                        val iconType = PinClassifier.classify(action.label)
                        repository.addVoicePin(
                            RideEventEntity(
                                rideId = "",
                                lat = pos.lat,
                                lon = pos.lon,
                                timeMillis = System.currentTimeMillis(),
                                type = iconType.name,
                                label = action.label,
                                note = "",
                                source = "MANUAL",
                            ),
                        )
                        "Pin „${action.label}“ wurde an deiner Position gespeichert."
                    }
                }
                is CompanionAction.HideRoute -> {
                    if (_state.value.running) {
                        "Während ein Ritt läuft, bleibt die Strecke aktiv."
                    } else {
                        hideRouteOverlay()
                        "Route wurde von der Karte ausgeblendet."
                    }
                }
                is CompanionAction.DeleteLastRide -> {
                    val rides = runCatching { repository.observeRides().first() }.getOrDefault(emptyList())
                        .filterNot { it.id == repository.voicePinRideId }
                    val latest = rides.firstOrNull()
                    if (latest == null) {
                        "Es ist kein gespeicherter Ritt zum Löschen vorhanden."
                    } else {
                        repository.deleteRide(latest.id)
                        val name = formatRideLabel(latest)
                        "Letzter Ritt „$name“ wurde gelöscht."
                    }
                }
                is CompanionAction.DeleteRideByName -> {
                    val rides = runCatching { repository.observeRides().first() }.getOrDefault(emptyList())
                        .filterNot { it.id == repository.voicePinRideId }
                    val match = action.matchedRideId?.let { id -> rides.firstOrNull { it.id == id } }
                        ?: findMatchingRide(rides, action.query)
                    if (match == null) {
                        "Ich habe keinen gespeicherten Ritt passend zu „${action.query}“ gefunden."
                    } else {
                        repository.deleteRide(match.id)
                        "Ritt „${formatRideLabel(match)}“ wurde gelöscht."
                    }
                }
                is CompanionAction.SetRidePaused -> {
                    if (!_state.value.running) {
                        "Aktuell läuft kein Ritt."
                    } else if (action.pause) {
                        pauseRide()
                        "Ritt-Messung pausiert."
                    } else {
                        resumeRide()
                        "Ritt-Messung läuft wieder."
                    }
                }
                is CompanionAction.SetNavigation -> {
                    if (action.start) {
                        if (_state.value.shownRideId == null) {
                            "Es ist gerade keine Route auf der Karte ausgewählt."
                        } else {
                            startNavigation()
                            "Navigation gestartet."
                        }
                    } else {
                        stopNavigation()
                        "Navigation beendet."
                    }
                }
                is CompanionAction.SaveFeedbackWish -> {
                    repository.addFeedbackNote(action.text)
                    "Feedback „${action.text}“ wurde in der Datenbank gespeichert."
                }
            }
            _state.value = _state.value.copy(
                companionTurns = _state.value.companionTurns + CompanionTurn(fromRider = false, text = confirmationText),
                bannerMessage = confirmationText,
            )
            speakMark(confirmationText)
        }
    }

    fun dismissAiAction() {
        _state.value = _state.value.copy(
            companionPendingAction = null,
            companionTurns = _state.value.companionTurns + CompanionTurn(fromRider = false, text = "Alles klar, abgebrochen."),
        )
    }

    fun setCompanionListening(listening: Boolean) {
        _state.value = _state.value.copy(companionListening = listening)
    }

    fun resetAiCompanionChat() {
        aiCompanion.resetConversation()
        _state.value = _state.value.copy(companionTurns = emptyList(), companionPendingAction = null)
    }

    private fun resolveProposedAction(
        action: CompanionAction?,
        rides: List<com.example.saddlemate.data.local.RideEntity>,
    ): CompanionAction? = when (action) {
        is CompanionAction.DeleteLastRide -> {
            val latest = rides.firstOrNull()
            if (latest != null) action.copy(previewName = formatRideLabel(latest)) else action
        }
        is CompanionAction.DeleteRideByName -> {
            val match = findMatchingRide(rides, action.query)
            if (match != null) {
                action.copy(matchedRideId = match.id, matchedLabel = formatRideLabel(match))
            } else {
                action
            }
        }
        else -> action
    }

    private fun findMatchingRide(
        rides: List<com.example.saddlemate.data.local.RideEntity>,
        query: String,
    ): com.example.saddlemate.data.local.RideEntity? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        return rides.firstOrNull { r ->
            r.name.lowercase().contains(q) ||
                r.note.lowercase().contains(q) ||
                formatRideLabel(r).lowercase().contains(q)
        }
    }

    private fun formatRideLabel(r: com.example.saddlemate.data.local.RideEntity): String {
        val fmt = java.text.SimpleDateFormat("dd.MM. HH:mm", java.util.Locale.GERMANY)
        val km = "%.1f km".format(r.distanceMeters / 1000.0)
        return if (r.name.isNotBlank()) "${r.name} ($km)" else "${fmt.format(java.util.Date(r.startedAtMillis))} ($km)"
    }

    private fun offlineQaAnswer(question: String): String? {
        val st = _state.value
        val route = if (st.shownTrack.size >= 2) st.shownTrack else repository.route(st.selectedRouteId)
        val pos = st.ownPosition ?: st.trail.lastOrNull()
        val rem = pos?.let { NavigationGuidance.status(route, it)?.remainingM }
        val nextHazard = st.radar.firstOrNull()
        val ctx = VoiceQaRouter.RideQaContext(
            warmupMinutes = st.warmupMinutes,
            requiredWarmupMinutes = st.requiredWarmupMinutes,
            cooldownNeededMinutes = st.cooldownNeededMinutes,
            distanceMeters = st.distanceMeters,
            remainingMeters = rem,
            welfareScore = st.welfare?.score ?: 100,
            symmetryPct = st.trotSymmetryPct,
            nextHazardLabel = nextHazard?.hazard?.label,
            nextHazardDistM = nextHazard?.distanceMeters,
        )
        return VoiceQaRouter.answer(question, ctx)
    }

    private fun buildCompanionContext(
        st: CockpitState,
        recentRides: List<com.example.saddlemate.data.local.RideEntity>,
    ): RideCompanionContext {
        val route = if (st.shownTrack.size >= 2) st.shownTrack else repository.route(st.selectedRouteId)
        val pos = st.ownPosition ?: st.trail.lastOrNull()
        val remM = pos?.let { NavigationGuidance.status(route, it)?.remainingM }
        val nextHazard = st.radar.firstOrNull()
        val gaitText = when (st.gait) {
            Gait.STANDSTILL -> "Stand"
            Gait.WALK -> "Schritt"
            Gait.TROT -> "Trab"
            Gait.CANTER -> "Galopp"
            Gait.GALLOP -> "Renngalopp"
        }
        return RideCompanionContext(
            horseName = st.horse?.name,
            horseAgeYears = st.horse?.ageYears,
            horseIsYoung = st.horse?.isYoung == true,
            hasLaminitisHistory = st.horse?.hasLaminitisHistory == true,
            kmUntilFarrier = st.horse?.farrierDueInKm,
            rideRunning = st.running,
            ridePaused = st.paused,
            gaitLabel = gaitText,
            speedKmh = st.currentSpeedKmh,
            distanceKm = st.distanceMeters / 1000.0,
            remainingKm = remM?.let { it / 1000.0 },
            warmupMinutes = st.warmupMinutes.toInt(),
            requiredWarmupMinutes = st.requiredWarmupMinutes.toInt(),
            cooldownNeededMinutes = st.cooldownNeededMinutes.toInt(),
            welfareScore = st.welfare?.score ?: 100,
            riderCalories = st.calories.riderKcal,
            horseCalories = st.calories.horseKcal,
            horseHeartRateBpm = st.bleHr.bpm,
            nextHazardLabel = nextHazard?.hazard?.label,
            nextHazardDistanceM = nextHazard?.distanceMeters?.toInt(),
            activeRouteName = st.shownRouteName,
            recentRideNames = recentRides.take(5).map(::formatRideLabel),
        )
    }

    /** Saves a detected >= 250 m canter stretch as a community map mark ("Galoppstrecke"). */
    fun saveCanterStretchMark(stretch: CanterStretch) {
        viewModelScope.launch {
            val horseId = settings.activeHorseId.value ?: MockData.horses.first().id
            repository.addNote(
                horseId,
                RideEventEntity(
                    rideId = "",
                    lat = stretch.midpoint.lat,
                    lon = stretch.midpoint.lon,
                    timeMillis = System.currentTimeMillis(),
                    type = "CANTER_STRETCH",
                    label = "Galoppstrecke (${stretch.lengthMeters.toInt()} m)",
                    note = "Automatisch erkannt",
                    source = "AUTO",
                ),
            )
            _state.value = _state.value.copy(
                detectedCanterStretches = _state.value.detectedCanterStretches.filterNot { it == stretch },
                bannerMessage = "Galoppstrecke gespeichert (${stretch.lengthMeters.toInt()} m)",
            )
        }
    }

    private fun startMotionMonitoring() {
        sensorJob?.cancel()
        sensorJob = viewModelScope.launch {
            runCatching {
                impactSensor.motionStream(fallDetector).collect { sample ->
                    val sym = symmetryTracker.onAccelSample(sample.magnitudeG, _state.value.gait)
                    if (sym != _state.value.trotSymmetryPct) {
                        _state.value = _state.value.copy(trotSymmetryPct = sym)
                    }
                    if (sample.fallResult == FallDetector.Result.FALL_CONFIRMED && _state.value.running) {
                        triggerFallAlert(fromTestButton = false)
                    }
                }
            }
        }
    }

    /** Short feedback for the rider: shown on the cockpit and spoken. */
    fun announce(text: String) {
        _state.value = _state.value.copy(bannerMessage = text)
        feedback.init()
        feedback.deliver(settings.audioMode.value.outputForAlert(), text)
    }

    /**
     * Speaks the text of a voice pin the rider tapped on the map. Works outside a ride too:
     * the speech engine is started here if it is not ready yet.
     */
    fun speakMark(text: String) {
        feedback.init()
        feedback.deliver(settings.audioMode.value.outputForAlert(), text)
    }

    /**
     * Shows a stored ride on the map: its track, coloured by speed. Only when no ride runs,
     * so a running ride is never replaced.
     */
    fun showStoredRide(rideId: String) {
        if (_state.value.running) return
        viewModelScope.launch {
            val points = repository.track(rideId)
            val ride = repository.ride(rideId)
            _state.value = _state.value.copy(
                shownTrack = points,
                shownRideId = rideId,
                shownRouteName = ride?.name?.ifBlank { "Gespeicherter Ritt" } ?: "Gespeicherter Ritt",
                routeHidden = false,
                navRouteId = null,
                navHint = null,
            )
        }
    }

    /**
     * Shows a catalogued route on the map so the rider can preview it and start navigation
     * along it without needing a previously recorded ride.
     */
    fun showCatalogRoute(routeId: String) {
        if (_state.value.running) return
        val info = RouteCatalog.byId(routeId) ?: return
        val points = repository.route(info.id)
        settings.selectRoute(info.id)
        _state.value = _state.value.copy(
            selectedRouteId = info.id,
            routeLengthMeters = RouteCatalog.lengthMeters(points),
            shownTrack = points,
            shownRideId = info.id,
            shownRouteName = info.name,
            routeHidden = false,
            navRouteId = null,
            navHint = null,
        )
    }

    /** Shows a dynamically generated Stallwechsel loop on the map WITHOUT auto-starting voice navigation. */
    fun showGeneratedRoute(id: String, name: String, points: List<GeoPoint>) {
        if (_state.value.running || points.size < 2) return
        navCoach.reset()
        _state.value = _state.value.copy(
            routeLengthMeters = RouteCatalog.lengthMeters(points),
            shownTrack = points,
            shownRideId = id,
            shownRouteName = name,
            routeHidden = false,
            navRouteId = null,
            navHint = null,
        )
    }

    /** Clears the currently displayed route preview & finished trail from the map (when not actively riding/navigating). */
    fun clearMapOverlaysOnTabSwitch() {
        if (_state.value.running || _state.value.navRouteId != null) return
        navCoach.reset()
        _state.value = _state.value.copy(
            shownTrack = emptyList(),
            shownRideId = null,
            shownRouteName = null,
            routeHidden = false,
            navRouteId = null,
            navHint = null,
            trail = emptyList(),
            radarEvents = emptyList(),
        )
    }

    /** Hides the route/navi overlay without forgetting the selected route, so it can be shown again. */
    fun hideRouteOverlay() {
        if (_state.value.running) return
        navCoach.reset()
        _state.value = _state.value.copy(
            shownTrack = emptyList(),
            shownRideId = null,
            shownRouteName = null,
            routeHidden = false,
            navRouteId = null,
            navHint = null,
            trail = emptyList(),
        )
    }

    /** Restores a previously hidden route/navi overlay. */
    fun showRouteOverlay() {
        _state.value = _state.value.copy(routeHidden = false)
    }

    fun connectBleHeartRate() = bleSensor.startScanAndConnect()

    fun startDummyBleHeartRate() = bleSensor.startDummyStream { _state.value.gait }

    fun disconnectBleHeartRate() = bleSensor.disconnect()

    /** Records a manual 15-s or Vet-Gate recovery pulse for the active/last ride. */
    fun recordVetGateRecoveryBpm(bpm: Int) {
        if (bpm <= 0) return
        _state.value = _state.value.copy(recoveryHr2MinBpm = bpm)
        val lastId = _state.value.lastRideId
        if (lastId != null && !_state.value.running) {
            viewModelScope.launch {
                val ride = repository.ride(lastId) ?: return@launch
                repository.saveRide(
                    CompletedRide(
                        id = ride.id,
                        horseId = ride.horseId,
                        startedAtMillis = ride.startedAtMillis,
                        analysis = RideAnalysis(
                            distanceMeters = ride.distanceMeters,
                            durationMs = ride.durationMs,
                            averageSpeedKmh = ride.averageSpeedKmh,
                            maxSpeedKmh = ride.maxSpeedKmh,
                            splits = emptyList(),
                            gaitTimeMs = emptyMap(),
                        ),
                        welfare = WelfareReport(
                            ride.welfareScore,
                            ride.tendonLoad,
                            ride.warnings.lines().filter { it.isNotBlank() },
                        ),
                        samples = emptyList(),
                        routeId = ride.routeId,
                        riderCalories = ride.riderCalories,
                        horseCalories = ride.horseCalories,
                        avgHorseHrBpm = ride.avgHorseHrBpm,
                        maxHorseHrBpm = ride.maxHorseHrBpm,
                        recoveryHr2MinBpm = bpm,
                    ),
                )
            }
        }
    }

    /** Changes the text of a map mark. Empty text is refused. */
    fun updateMark(mark: RideEventEntity, text: String) {
        val label = text.trim()
        if (label.isEmpty()) return
        viewModelScope.launch { repository.updateEvent(mark.copy(label = label)) }
    }

    /** Deletes a map mark. */
    fun deleteMark(mark: RideEventEntity) {
        viewModelScope.launch { repository.deleteEvent(mark) }
    }

    /**
     * Navigation along the chosen route: updates the hint on the map and speaks the messages
     * (turn ahead, remaining distance, arrival, off route). Runs for each own position fix.
     */
    private fun navigate(p: GeoPoint) {
        if (_state.value.navRouteId == null) return
        val route = _state.value.shownTrack
        val status = NavigationGuidance.status(route, p) ?: return
        _state.value = _state.value.copy(navHint = NavigationGuidance.hint(status))
        navCoach.messages(status, p).forEach { text -> announce(text) }
    }

    /** Starts navigation on the shown route. Stage 1: only the route is marked as the target. */
    fun startNavigation() {
        val id = _state.value.shownRideId ?: return
        navCoach.reset()
        _state.value = _state.value.copy(navRouteId = id)
        val p = _state.value.ownPosition
        if (p != null) navigate(p)
    }

    /** Stops the navigation target. */
    fun stopNavigation() {
        navCoach.reset()
        _state.value = _state.value.copy(navRouteId = null, navHint = null)
    }

    /** Removes the stored ride from the map again. */
    fun clearStoredRide() {
        if (_state.value.running) return
        _state.value = _state.value.copy(shownTrack = emptyList(), shownRideId = null)
    }

    /** Closes the summary of the last ride. */
    fun dismissSummary() {
        _state.value = _state.value.copy(lastSummary = null, lastRideId = null)
    }

    /** Renames the last finished ride (with optional note) and closes the summary popup. */
    fun renameLastRideAndDismiss(name: String, note: String = "") {
        val id = _state.value.lastRideId
        val trimmedName = name.trim()
        val trimmedNote = note.trim()
        if (id != null && (trimmedName.isNotEmpty() || trimmedNote.isNotEmpty())) {
            viewModelScope.launch { repository.renameRide(id, trimmedName, trimmedNote) }
        }
        dismissSummary()
    }

    fun stop() {
        job?.cancel()
        job = null
        sensorJob?.cancel()
        sensorJob = null
        if (!_state.value.isSimulating) {
            appContext.startService(Intent(appContext, RideService::class.java).setAction(RideService.ACTION_STOP))
        }
        viewModelScope.launch { finish() }
    }

    /**
     * Records the ride. The foreground service [RideService] keeps the GPS running with the
     * screen off; its fixes arrive here and go through [processPoint] when not paused.
     */
    private suspend fun runRide(horse: Horse) {
        var elapsedSec = 0
        RideService.fixes.collect { point: GeoPoint ->
            if (_state.value.paused) {
                _state.value = _state.value.copy(ownPosition = point)
                return@collect
            }
            processPoint(point, horse, elapsedSec++)
        }
    }

    private fun processPoint(point: GeoPoint, horse: Horse, elapsedSec: Int) {
        val previous = track.lastOrNull()
        track += point
        if (previous != null) headingDeg = radar.bearingDeg(previous, point)
        val dtMs = if (previous != null && telemetry.isContinuousSegment(previous, point)) {
            (point.timeMillis - previous.timeMillis).coerceAtLeast(0L)
        } else {
            0L
        }
        val analysis = telemetry.analyze(track.toList())
        val speedKmh = telemetry.smoothedSpeedKmh(track)
        val gait = telemetry.inferGait(speedKmh)

        // Warm-Up & Cool-Down Guardian: accumulate initial walk before first trot/canter/gallop;
        // fast work adds cool-down walk time, walk afterwards pays it down.
        when (gait) {
            Gait.WALK -> {
                if (!hasStartedFastWork) warmupMs += dtMs
                else cooldownDebtMs = (cooldownDebtMs - dtMs).coerceAtLeast(0L)
            }
            Gait.TROT -> {
                hasStartedFastWork = true
                cooldownDebtMs += (dtMs / 3L)
            }
            Gait.CANTER, Gait.GALLOP -> {
                hasStartedFastWork = true
                cooldownDebtMs += dtMs
            }
            Gait.STANDSTILL -> Unit
        }

        // Surface-load check against nearest route segment surface
        val surface = nearestRouteSurface(point, _state.value.selectedRouteId)
        val surfaceWarn = SurfaceLoadTracker.checkLoad(gait, surface, horse.hasLaminitisHistory)
        val nowMs = System.currentTimeMillis()
        if (surfaceWarn != null && nowMs - lastSurfaceWarnAtMs > 20_000L) {
            lastSurfaceWarnAtMs = nowMs
            feedback.deliver(settings.audioMode.value.outputForAlert(), surfaceWarn)
        }

        val alerts = radar.evaluate(point, headingDeg, repository.hazards(_state.value.selectedRouteId))
        val newEvents = announce(alerts, point)
        announceNearPins(point)
        val progress = if (routeLength > 0) (analysis.distanceMeters / routeLength).coerceIn(0.0, 1.0) else 0.0
        val profile = settings.riderProfile.value
        val calories = CalorieCalculator.estimate(
            gaitTimeMs = analysis.gaitTimeMs,
            riderWeightKg = profile.weightKg,
            horseWeightKg = horse.weightKg,
            riderProfile = profile,
        )
        _state.value = _state.value.copy(
            elapsedSec = elapsedSec,
            distanceMeters = analysis.distanceMeters,
            currentSpeedKmh = speedKmh,
            gait = gait,
            radar = alerts,
            welfare = welfareEngine.evaluate(analysis, horse, warmupMs, temperatureC = liveTemperatureC),
            trail = track.toList(),
            radarEvents = _state.value.radarEvents + newEvents,
            routeProgress = progress,
            calories = calories,
            warmupMinutes = warmupMs / 60_000.0,
            cooldownNeededMinutes = cooldownDebtMs / 60_000.0,
            surfaceWarning = surfaceWarn,
        )
    }

    private fun nearestRouteSurface(point: GeoPoint, routeId: String): String? {
        val info = RouteCatalog.byId(routeId) ?: return null
        val segments = runCatching { com.example.saddlemate.data.mock.SurfaceData.load(appContext, info) }.getOrDefault(emptyList())
        var bestDist = Double.MAX_VALUE
        var bestSurface: String? = null
        for (seg in segments) {
            for (p in seg.points) {
                val d = telemetry.distanceMeters(point, p)
                if (d < bestDist) {
                    bestDist = d
                    bestSurface = seg.surface
                }
            }
        }
        return if (bestDist <= 60.0) bestSurface else null
    }

    /** Speaks each voice pin within reach once per ride. */
    private fun announceNearPins(point: GeoPoint) {
        val due = PinProximity.dueNow(point, voicePins, spokenPins)
        for (pin in due) {
            spokenPins += pin.id
            feedback.deliver(settings.audioMode.value.outputForAlert(), pin.text)
        }
    }

    /** Announces each hazard once per ride and returns the events it created. */
    private fun announce(alerts: List<RadarAlert>, position: GeoPoint): List<RadarEvent> {
        val mode = settings.audioMode.value
        val events = mutableListOf<RadarEvent>()
        for (alert in alerts) {
            if (!spokenAlerts.add(alert.hazard.id)) continue
            val text = "${alert.hazard.label}, ${alert.side.toGerman()}, ${alert.distanceMeters.toInt()} Meter"
            feedback.deliver(mode.outputForAlert(), text)
            events += RadarEvent(
                hazard = alert.hazard,
                position = position,
                side = alert.side,
                distanceMeters = alert.distanceMeters,
            )
        }
        return events
    }

    private suspend fun finish() {
        if (!_state.value.running) return
        val analysis = telemetry.analyze(track.toList())
        val horse = _state.value.horse ?: return
        val welfare: WelfareReport = welfareEngine.evaluate(analysis, horse, warmupMs, temperatureC = liveTemperatureC)
        // Same id as the one the service wrote the track under.
        val id = currentRideId ?: UUID.randomUUID().toString()
        rideStore.end()
        currentRideId = null
        val autoEvents = _state.value.radarEvents.map { event ->
            RideEventEntity(
                rideId = id,
                lat = event.position.lat,
                lon = event.position.lon,
                timeMillis = event.position.timeMillis,
                type = event.hazard.type.name,
                label = event.hazard.label,
                source = "AUTO",
            )
        } + rideFallEvents.map { it.copy(rideId = id) }
        val profile = settings.riderProfile.value
        val calories = CalorieCalculator.estimate(
            gaitTimeMs = analysis.gaitTimeMs,
            riderWeightKg = profile.weightKg,
            horseWeightKg = horse.weightKg,
            riderProfile = profile,
        )
        val (avgHr, maxHr) = VitalMonitor.stats(hrSamples)
        repository.saveRide(
            CompletedRide(
                id = id,
                horseId = horse.id,
                startedAtMillis = rideStart,
                analysis = analysis,
                welfare = welfare,
                samples = track.toList(),
                routeId = _state.value.selectedRouteId,
                events = autoEvents,
                riderCalories = calories.riderKcal,
                horseCalories = calories.horseKcal,
                avgHorseHrBpm = avgHr,
                maxHorseHrBpm = maxHr,
                recoveryHr2MinBpm = _state.value.recoveryHr2MinBpm,
            ),
        )
        val canterStretches = CanterStretchDetector.detect(track.toList(), telemetry)
        feedback.shutdown()
        _state.value = _state.value.copy(
            running = false,
            paused = false,
            isSimulating = false,
            lastSummary = analysis,
            lastRideId = id,
            welfare = welfare,
            calories = calories,
            detectedCanterStretches = canterStretches,
            bannerMessage = "Ritt beendet",
        )
    }

    private fun RelativeSide.toGerman() = when (this) {
        RelativeSide.AHEAD -> "geradeaus"
        RelativeSide.LEFT -> "links"
        RelativeSide.RIGHT -> "rechts"
    }

}
