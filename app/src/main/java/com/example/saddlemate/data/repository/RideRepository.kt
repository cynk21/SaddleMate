package com.example.saddlemate.data.repository

import android.content.Context
import com.example.saddlemate.data.local.FeedbackNoteDao
import com.example.saddlemate.data.local.FeedbackNoteEntity
import com.example.saddlemate.data.local.HorseDao
import com.example.saddlemate.data.local.HorseEntity
import com.example.saddlemate.data.local.OwnRouteDao
import com.example.saddlemate.data.local.OwnRouteEntity
import com.example.saddlemate.data.local.RideDao
import com.example.saddlemate.data.local.RideEntity
import com.example.saddlemate.data.local.RideEventEntity
import com.example.saddlemate.data.local.RideSampleEntity
import com.example.saddlemate.data.mock.MockData
import com.example.saddlemate.data.mock.RouteCatalog
import com.example.saddlemate.data.remote.CommunityRouteItem
import com.example.saddlemate.data.remote.FirebaseSyncClient
import com.example.saddlemate.domain.FeedbackStoryFormatter
import com.example.saddlemate.domain.GeoPoint
import com.example.saddlemate.domain.PinProximity
import com.example.saddlemate.domain.Horse
import com.example.saddlemate.domain.HazardMarker
import com.example.saddlemate.domain.RideAnalysis
import com.example.saddlemate.domain.WelfareReport
import com.example.saddlemate.store.RideSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** A finished ride ready to be persisted. */
data class CompletedRide(
    val id: String,
    val horseId: String,
    val startedAtMillis: Long,
    val analysis: RideAnalysis,
    val welfare: WelfareReport,
    val samples: List<GeoPoint>,
    val routeId: String = "",
    /** Radar events recorded during the ride (source = AUTO). */
    val events: List<RideEventEntity> = emptyList(),
    val riderCalories: Int = 0,
    val horseCalories: Int = 0,
    val avgHorseHrBpm: Int = 0,
    val maxHorseHrBpm: Int = 0,
    val recoveryHr2MinBpm: Int = 0,
)

/** Single source of truth for horses and rides: local Room + automatic Cloud Firestore sync. */
@Singleton
class RideRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val horseDao: HorseDao,
    private val rideDao: RideDao,
    private val ownRouteDao: OwnRouteDao,
    private val feedbackNoteDao: FeedbackNoteDao,
    private val firebaseSync: FirebaseSyncClient,
    private val settings: RideSettings,
) {
    /** General app feedback & wishes recorded by the rider as backlog tickets. */
    fun observeFeedbackNotes(): Flow<List<FeedbackNoteEntity>> = feedbackNoteDao.observeAll()

    suspend fun addFeedbackNote(text: String) {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            val entity = FeedbackNoteEntity(
                text = trimmed,
                createdAtMillis = System.currentTimeMillis(),
                status = "NEW",
                priority = FeedbackStoryFormatter.suggestPriority(trimmed),
                userStory = FeedbackStoryFormatter.buildUserStory(trimmed),
            )
            val id = feedbackNoteDao.insert(entity)
            firebaseSync.pushFeedbackNote(entity.copy(id = id))
        }
    }

    suspend fun updateFeedbackNote(note: FeedbackNoteEntity) {
        feedbackNoteDao.update(note)
        firebaseSync.pushFeedbackNote(note)
    }

    suspend fun deleteFeedbackNote(note: FeedbackNoteEntity) {
        feedbackNoteDao.delete(note)
        firebaseSync.deleteFeedbackNoteRemote(note.id)
    }
    fun observeHorses(): Flow<List<Horse>> =
        horseDao.observeAll().map { list -> list.map { it.toDomain() } }

    /** Rides for the list. The internal "notes" rides that hold map marks are hidden. */
    fun observeRides(): Flow<List<RideEntity>> =
        rideDao.observeAll().map { list -> list.filterNot { it.id.startsWith("notes-") } }

    suspend fun ride(id: String): RideEntity? = rideDao.byId(id)

    suspend fun horse(id: String): Horse? = horseDao.byId(id)?.toDomain()

    /** Id of the rider's "Notizen" ride, which collects map marks taken outside a ride. */
    fun notesRideId(horseId: String) = "notes-$horseId"

    /**
     * One place for all voice pins. Pins are not tied to a horse: every horse sees the same pins.
     */
    val voicePinRideId = "voice-pins"

    private fun pinKey(event: RideEventEntity): String = "${event.timeMillis}|${event.label}"

    /** All voice pins (local + shared community pins from Firestore), excluding deleted/hidden ones, newest first. */
    fun observeVoicePins(): Flow<List<RideEventEntity>> =
        combine(
            rideDao.observeEvents(voicePinRideId),
            firebaseSync.observeCommunityPins(),
            settings.hiddenPinKeys,
        ) { local, remote, hidden ->
            val localTimes = local.map { it.timeMillis }.toSet()
            val visibleRemote = remote.filterNot { it.timeMillis in localTimes || pinKey(it) in hidden }
            (local + visibleRemote).sortedByDescending { it.timeMillis }
        }

    fun observeCommunityRoutes(): Flow<List<CommunityRouteItem>> = firebaseSync.observeCommunityRoutes()

    fun observeNotes(horseId: String): Flow<List<RideEventEntity>> = rideDao.observeEvents(notesRideId(horseId))

    /** Voice pins as the ride sees them: id, position and text. Same for every horse. */
    suspend fun voicePins(): List<PinProximity.Pin> =
        rideDao.events(voicePinRideId)
            .map { PinProximity.Pin(it.id.toString(), GeoPoint(it.lat, it.lon, it.timeMillis), it.label) }

    /** Creates the shared pin container ride once. It holds no horse. */
    private suspend fun ensureRide(rideId: String, horseId: String) {
        if (rideDao.byId(rideId) == null) {
            rideDao.insertRide(
                RideEntity(
                    id = rideId,
                    horseId = horseId,
                    startedAtMillis = System.currentTimeMillis(),
                    durationMs = 0L,
                    distanceMeters = 0.0,
                    averageSpeedKmh = 0.0,
                    maxSpeedKmh = 0.0,
                    welfareScore = 100,
                    tendonLoad = 0.0,
                    warnings = "",
                ),
            )
        }
    }

    /** Stores a voice pin in the shared pin store and immediately pushes it to Cloud Firestore. */
    suspend fun addVoicePin(event: RideEventEntity) {
        // The container ride needs an existing horse (foreign key). Pins still show for every horse.
        val owner = MockData.horses.first().id
        ensureRide(voicePinRideId, horseId = owner)
        val saved = event.copy(id = 0, rideId = voicePinRideId, source = "MANUAL")
        rideDao.insertEvents(listOf(saved))
        val stored = rideDao.events(voicePinRideId).lastOrNull { it.timeMillis == saved.timeMillis } ?: saved
        firebaseSync.pushPin(stored, shareWithCommunity = true)
    }

    /** Stores a map mark taken outside a ride in the horse's "Notizen" ride and pushes it to Firestore. */
    suspend fun addNote(horseId: String, event: RideEventEntity) {
        val rideId = notesRideId(horseId)
        if (rideDao.byId(rideId) == null) {
            rideDao.insertRide(
                RideEntity(
                    id = rideId,
                    horseId = horseId,
                    startedAtMillis = System.currentTimeMillis(),
                    durationMs = 0L,
                    distanceMeters = 0.0,
                    averageSpeedKmh = 0.0,
                    maxSpeedKmh = 0.0,
                    welfareScore = 100,
                    tendonLoad = 0.0,
                    warnings = "",
                ),
            )
        }
        val before = rideDao.events(rideId).size
        val saved = event.copy(id = 0, rideId = rideId, source = "MANUAL")
        rideDao.insertEvents(listOf(saved))
        val stored = rideDao.events(rideId).lastOrNull { it.timeMillis == saved.timeMillis } ?: saved
        firebaseSync.pushPin(stored, shareWithCommunity = true)
        val after = rideDao.events(rideId).size
        android.util.Log.i("PinDebug", "addNote ride=$rideId type=${event.type} label=${event.label} before=$before after=$after")
    }

    /** Hazards of a route. Only the Weinberg route has hazards so far. */
    fun hazards(routeId: String = RouteCatalog.default.id): List<HazardMarker> =
        if (routeId == RouteCatalog.default.id) weinbergHazardsCache ?: MockData.weinbergHazards(route(routeId)).also { weinbergHazardsCache = it } else emptyList()

    private var weinbergHazardsCache: List<HazardMarker>? = null

    private val routeCache = mutableMapOf<String, List<GeoPoint>>()

    /** Ordered points of a route, loaded once per id from the offline asset. Unknown id: default route. */
    fun route(routeId: String): List<GeoPoint> {
        val info = RouteCatalog.byId(routeId) ?: RouteCatalog.default
        return routeCache.getOrPut(info.id) { RouteCatalog.load(context, info) }
    }

    /** The default route, kept for callers that do not choose a route. */
    fun activeRoute(): List<GeoPoint> = route(RouteCatalog.default.id)

    suspend fun seedIfEmpty() {
        if (horseDao.count() == 0) {
            MockData.horses.forEach { horseDao.upsert(it.toEntity()) }
        }
    }

    suspend fun saveRide(ride: CompletedRide) {
        val entity = RideEntity(
            id = ride.id,
            horseId = ride.horseId,
            startedAtMillis = ride.startedAtMillis,
            durationMs = ride.analysis.durationMs,
            distanceMeters = ride.analysis.distanceMeters,
            averageSpeedKmh = ride.analysis.averageSpeedKmh,
            maxSpeedKmh = ride.analysis.maxSpeedKmh,
            welfareScore = ride.welfare.score,
            tendonLoad = ride.welfare.tendonLoad,
            warnings = ride.welfare.warnings.joinToString("\n"),
            routeId = ride.routeId,
            ascentM = ride.analysis.elevation.ascentM,
            descentM = ride.analysis.elevation.descentM,
            riderCalories = ride.riderCalories,
            horseCalories = ride.horseCalories,
            avgHorseHrBpm = ride.avgHorseHrBpm,
            maxHorseHrBpm = ride.maxHorseHrBpm,
            recoveryHr2MinBpm = ride.recoveryHr2MinBpm,
        )
        rideDao.insertRide(entity)
        // The service writes each fix while the ride runs. Only if none reached the database
        // (e.g. the service did not start) the in-memory track is written here, so no duplicates.
        if (rideDao.samples(ride.id).isEmpty()) {
            rideDao.insertSamples(
                ride.samples.map { RideSampleEntity(rideId = ride.id, lat = it.lat, lon = it.lon, timeMillis = it.timeMillis) },
            )
        }
        if (ride.events.isNotEmpty()) {
            rideDao.insertEvents(ride.events.map { it.copy(id = 0, rideId = ride.id) })
        }
        horseDao.byId(ride.horseId)?.let { horseEntity ->
            val updatedHorse = horseEntity.copy(kmSinceFarrier = horseEntity.kmSinceFarrier + ride.analysis.distanceMeters / 1000.0)
            horseDao.upsert(updatedHorse)
            firebaseSync.pushHorse(updatedHorse.toDomain())
        }
        val storedTrack = track(ride.id).ifEmpty { ride.samples }
        firebaseSync.pushRide(entity, storedTrack)
    }

    /** Stored track of a ride, in time order. */
    suspend fun track(rideId: String): List<GeoPoint> =
        rideDao.samples(rideId).map { GeoPoint(it.lat, it.lon, it.timeMillis) }

    fun observeEvents(rideId: String): Flow<List<RideEventEntity>> = rideDao.observeEvents(rideId)

    suspend fun events(rideId: String): List<RideEventEntity> = rideDao.events(rideId)

    /** Adds a hand-made event on a stored ride. */
    suspend fun addEvent(event: RideEventEntity) {
        val saved = event.copy(id = 0, source = "MANUAL")
        rideDao.insertEvents(listOf(saved))
        firebaseSync.pushPin(saved, shareWithCommunity = true)
    }

    /** Updates an event's type, label or note. Automatic events stay AUTO but become editable. */
    suspend fun updateEvent(event: RideEventEntity) {
        val updated = event.copy(source = "MANUAL")
        rideDao.updateEvent(updated)
        firebaseSync.pushPin(updated, shareWithCommunity = true)
    }

    /** Deletes a pin/event locally (Room), hides it if it came from another community user, and deletes it in Firestore. */
    suspend fun deleteEvent(event: RideEventEntity) {
        rideDao.deleteEvent(event)
        rideDao.deleteEventMatching(event.id, event.timeMillis, event.label)
        settings.hidePinKey(pinKey(event))
        firebaseSync.deletePinRemote(event)
    }

    /** Removes every voice pin locally (Room) and from Cloud Firestore, and hides any remaining community copies. */
    suspend fun deleteAllVoicePins() {
        val visible = runCatching { observeVoicePins().first() }.getOrDefault(emptyList())
        settings.hidePinKeys(visible.map(::pinKey))
        rideDao.deleteAllVoicePinsEverywhere()
        firebaseSync.deleteAllPinsRemote()
    }

    suspend fun setVisibility(rideId: String, visibility: String) {
        rideDao.setVisibility(rideId, visibility)
        rideDao.byId(rideId)?.let { r ->
            firebaseSync.pushRide(r, track(rideId))
        }
    }

    suspend fun deleteRide(rideId: String) = rideDao.deleteRide(rideId)

    /** Renames a ride and sets its note, and updates Cloud Firestore automatically. */
    suspend fun renameRide(rideId: String, name: String, note: String) {
        rideDao.rename(rideId, name.trim(), note.trim())
        rideDao.byId(rideId)?.let { r ->
            firebaseSync.pushRide(r, track(rideId))
        }
    }

    /** The rider's own routes. Standard routes from the catalogue are never in this list. */
    fun observeOwnRoutes(): Flow<List<OwnRouteEntity>> = ownRouteDao.observeAll()

    suspend fun renameOwnRoute(id: String, name: String) = ownRouteDao.rename(id, name.trim())

    /** Deletes an own route. Standard routes cannot be reached here, so they cannot be deleted. */
    suspend fun deleteOwnRoute(id: String) = ownRouteDao.delete(id)

    /** Saves an edited horse (name, age, farrier interval) and syncs it to Cloud Firestore. */
    suspend fun saveHorse(horse: Horse) {
        horseDao.upsert(horse.toEntity())
        firebaseSync.pushHorse(horse)
    }

    /**
     * Deletes a horse. Its rides go with it (foreign key cascade). If it was the active horse,
     * the caller resets the selection.
     */
    suspend fun deleteHorse(horseId: String) {
        horseDao.byId(horseId)?.let { horseDao.delete(it) }
    }

    private fun HorseEntity.toDomain() = Horse(
        id = id,
        name = name,
        ageYears = ageYears,
        hasLaminitisHistory = hasLaminitisHistory,
        kmSinceFarrier = kmSinceFarrier,
        farrierIntervalKm = farrierIntervalKm,
        breed = breed,
        weightKg = weightKg,
        heightCm = heightCm,
        photoPath = photoPath,
        notes = notes,
    )

    private fun Horse.toEntity() = HorseEntity(
        id = id,
        name = name,
        ageYears = ageYears,
        hasLaminitisHistory = hasLaminitisHistory,
        kmSinceFarrier = kmSinceFarrier,
        farrierIntervalKm = farrierIntervalKm,
        breed = breed,
        weightKg = weightKg,
        heightCm = heightCm,
        photoPath = photoPath,
        notes = notes,
    )
}
