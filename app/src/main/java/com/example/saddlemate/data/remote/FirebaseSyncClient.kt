package com.example.saddlemate.data.remote

import com.example.saddlemate.data.local.FeedbackNoteEntity
import com.example.saddlemate.data.local.RideEntity
import com.example.saddlemate.data.local.RideEventEntity
import com.example.saddlemate.domain.FeedbackStoryFormatter
import com.example.saddlemate.domain.GeoPoint
import com.example.saddlemate.domain.Horse
import com.example.saddlemate.store.RideSettings
import com.google.firebase.Firebase
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class SyncSummary(
    val ok: Boolean,
    val message: String,
    val ticketsSynced: Int = 0,
    val ridesSynced: Int = 0,
    val horsesSynced: Int = 0,
    val pinsSynced: Int = 0,
)

data class AuthUserInfo(
    val uid: String = "",
    val email: String? = null,
    val isAnonymous: Boolean = true,
    val isSignedIn: Boolean = false,
)

data class CommunityRouteItem(
    val id: String,
    val uid: String,
    val authorLabel: String,
    val name: String,
    val distanceMeters: Double,
    val points: List<GeoPoint>,
    val createdAtMillis: Long,
)

/**
 * Cloud Firestore & Firebase Auth client (`saddlemate-db` on `reiterapp-saddlemate`).
 *
 * - Supports permanent Email/Password account sign-in, registration & anonymous-to-email account linking
 *   so data is preserved across device switches, with automatic anonymous fallback.
 * - Automatically syncs horses, rides, voice/map pins, and feedback User Stories into Firestore
 *   as soon as they are created or transcribed.
 * - Reads and publishes shared community pins (`communityPins`) and shared routes (`communityRoutes`)
 *   across all riders.
 */
@Singleton
class FirebaseSyncClient @Inject constructor(
    private val settings: RideSettings,
) {

    fun observeAuthUser(): Flow<AuthUserInfo> = callbackFlow {
        val auth = runCatching { Firebase.auth }.getOrNull()
        if (auth == null) {
            trySend(AuthUserInfo())
            close()
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { fa ->
            val u = fa.currentUser
            trySend(
                if (u == null) AuthUserInfo()
                else AuthUserInfo(
                    uid = u.uid,
                    email = u.email,
                    isAnonymous = u.isAnonymous,
                    isSignedIn = true,
                ),
            )
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    /** Signs in with an existing Email/Password account. */
    suspend fun signInWithEmail(email: String, password: String): Result<AuthUserInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val auth = Firebase.auth
                val res = auth.signInWithEmailAndPassword(email.trim(), password).await()
                val u = res.user ?: throw IllegalStateException("Kein Benutzerkonto gefunden.")
                AuthUserInfo(uid = u.uid, email = u.email, isAnonymous = u.isAnonymous, isSignedIn = true)
            }
        }

    /**
     * Registers or links an Email/Password account. If the rider already has an anonymous session,
     * the anonymous UID is linked so all existing cloud documents remain under the same UID.
     */
    suspend fun registerOrLinkEmail(email: String, password: String): Result<AuthUserInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val auth = Firebase.auth
                val cleanEmail = email.trim()
                val current = auth.currentUser
                val user = if (current != null && current.isAnonymous) {
                    val cred = EmailAuthProvider.getCredential(cleanEmail, password)
                    runCatching { current.linkWithCredential(cred).await().user }
                        .getOrElse { auth.createUserWithEmailAndPassword(cleanEmail, password).await().user }
                } else {
                    auth.createUserWithEmailAndPassword(cleanEmail, password).await().user
                } ?: throw IllegalStateException("Registrierung fehlgeschlagen.")
                AuthUserInfo(uid = user.uid, email = user.email, isAnonymous = user.isAnonymous, isSignedIn = true)
            }
        }

    suspend fun signOutToAnonymous(): Result<AuthUserInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val auth = Firebase.auth
            auth.signOut()
            val u = auth.signInAnonymously().await().user
            if (u != null) AuthUserInfo(uid = u.uid, email = u.email, isAnonymous = u.isAnonymous, isSignedIn = true)
            else AuthUserInfo()
        }
    }

    private suspend fun ensureUid(): Pair<String, String> {
        val auth = Firebase.auth
        val u = auth.currentUser ?: auth.signInAnonymously().await().user
            ?: throw IllegalStateException("Firebase-Anmeldung fehlgeschlagen.")
        // Privacy: never leak email prefixes publicly in communityRoutes. Use optional rider first name or "Reiter".
        val profileFirstName = settings.riderProfile.value.name
            .trim()
            .substringBefore(' ')
            .take(30)
        val author = profileFirstName.ifBlank { "Reiter" }
        return u.uid to author
    }

    /** Immediately saves a single feedback note (and its User Story) into `users/{uid}/feedbackTickets` and `backlogTickets`. */
    suspend fun pushFeedbackNote(note: FeedbackNoteEntity): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val (uid, _) = ensureUid()
            val db = Firebase.firestore("saddlemate-db")
            val docId = note.id.toString()
            val payload = buildTicketMap(uid, note)
            db.collection("users").document(uid)
                .collection("feedbackTickets").document(docId)
                .set(payload)
                .await()
            db.collection("backlogTickets").document("${uid}_$docId")
                .set(payload)
                .await()
            true
        }.getOrDefault(false)
    }

    suspend fun deleteFeedbackNoteRemote(noteId: Long): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val (uid, _) = ensureUid()
            val db = Firebase.firestore("saddlemate-db")
            val docId = noteId.toString()
            db.collection("users").document(uid)
                .collection("feedbackTickets").document(docId)
                .delete()
                .await()
            db.collection("backlogTickets").document("${uid}_$docId")
                .delete()
                .await()
            true
        }.getOrDefault(false)
    }

    /** Immediately saves a voice pin or map mark to `users/{uid}/mapPins` and shares it in `communityPins`. */
    suspend fun pushPin(pin: RideEventEntity, shareWithCommunity: Boolean = true): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val (uid, _) = ensureUid()
                val db = Firebase.firestore("saddlemate-db")
                val docId = if (pin.id > 0L) pin.id.toString() else "${pin.timeMillis}"
                val payload = buildPinMap(uid, pin)
                db.collection("users").document(uid)
                    .collection("mapPins").document(docId)
                    .set(payload)
                    .await()
                if (shareWithCommunity) {
                    db.collection("communityPins").document("${uid}_$docId")
                        .set(payload)
                        .await()
                }
                true
            }.getOrDefault(false)
        }

    /** Deletes a voice pin / map mark from both `users/{uid}/mapPins` and `communityPins` in Firestore. */
    suspend fun deletePinRemote(pin: RideEventEntity): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val (uid, _) = ensureUid()
            val db = Firebase.firestore("saddlemate-db")
            val candidateIds = buildSet {
                if (pin.id > 0L) add(pin.id.toString())
                if (pin.timeMillis > 0L) add(pin.timeMillis.toString())
            }
            for (docId in candidateIds) {
                runCatching {
                    db.collection("users").document(uid)
                        .collection("mapPins").document(docId)
                        .delete()
                        .await()
                }
                runCatching {
                    db.collection("communityPins").document("${uid}_$docId")
                        .delete()
                        .await()
                }
            }
            // Fallback query by owner + timeMillis in case the docId came from a different local id or previous sync
            if (pin.timeMillis > 0L) {
                val userMatches = runCatching {
                    db.collection("users").document(uid)
                        .collection("mapPins")
                        .whereEqualTo("timeMillis", pin.timeMillis)
                        .get()
                        .await()
                }.getOrNull()
                userMatches?.documents?.forEach { doc -> runCatching { doc.reference.delete().await() } }

                val commMatches = runCatching {
                    db.collection("communityPins")
                        .whereEqualTo("uid", uid)
                        .whereEqualTo("timeMillis", pin.timeMillis)
                        .get()
                        .await()
                }.getOrNull()
                commMatches?.documents?.forEach { doc -> runCatching { doc.reference.delete().await() } }
            }
            true
        }.getOrDefault(false)
    }

    /** Deletes all map/voice pins owned by the current user from Firestore (`users/{uid}/mapPins` & `communityPins`). */
    suspend fun deleteAllPinsRemote(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val (uid, _) = ensureUid()
            val db = Firebase.firestore("saddlemate-db")
            val userPins = db.collection("users").document(uid).collection("mapPins").get().await()
            userPins.documents.forEach { doc -> runCatching { doc.reference.delete().await() } }
            val commPins = db.collection("communityPins").whereEqualTo("uid", uid).get().await()
            commPins.documents.forEach { doc -> runCatching { doc.reference.delete().await() } }
            true
        }.getOrDefault(false)
    }

    /** Immediately saves a horse profile to `users/{uid}/horses/{horseId}`. */
    suspend fun pushHorse(horse: Horse): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val (uid, _) = ensureUid()
            val db = Firebase.firestore("saddlemate-db")
            db.collection("users").document(uid)
                .collection("horses").document(horse.id)
                .set(buildHorseMap(uid, horse))
                .await()
            true
        }.getOrDefault(false)
    }

    /** Immediately saves a ride session to `users/{uid}/rideSessions/{rideId}` and, if public, to `communityRoutes`. */
    suspend fun pushRide(ride: RideEntity, trackPoints: List<GeoPoint> = emptyList()): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val (uid, author) = ensureUid()
                val db = Firebase.firestore("saddlemate-db")
                db.collection("users").document(uid)
                    .collection("rideSessions").document(ride.id)
                    .set(buildRideMap(uid, ride))
                    .await()
                if (ride.visibility == "public" && trackPoints.size >= 2) {
                    db.collection("communityRoutes").document("${uid}_${ride.id}")
                        .set(buildCommunityRouteMap(uid, author, ride, trackPoints))
                        .await()
                } else if (ride.visibility != "public") {
                    db.collection("communityRoutes").document("${uid}_${ride.id}")
                        .delete()
                        .await()
                }
                true
            }.getOrDefault(false)
        }

    /** Real-time stream of shared community pins (`communityPins`) across all riders. */
    fun observeCommunityPins(): Flow<List<RideEventEntity>> = callbackFlow {
        val db = runCatching { Firebase.firestore("saddlemate-db") }.getOrNull()
        if (db == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val reg = db.collection("communityPins")
            .limit(100)
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    val lat = doc.getDouble("lat") ?: return@mapNotNull null
                    val lon = doc.getDouble("lon") ?: return@mapNotNull null
                    val timeMillis = doc.getLong("timeMillis") ?: 0L
                    val type = doc.getString("type") ?: "NOTE"
                    val label = doc.getString("label") ?: return@mapNotNull null
                    val note = doc.getString("note") ?: ""
                    val pinId = doc.getLong("pinId") ?: (doc.id.hashCode().toLong() and 0x7fffffffL)
                    RideEventEntity(
                        id = pinId,
                        rideId = "community-pins",
                        lat = lat,
                        lon = lon,
                        timeMillis = timeMillis,
                        type = type,
                        label = label,
                        note = note,
                        source = "COMMUNITY",
                    )
                }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Real-time stream of shared community routes (`communityRoutes`) across all riders. */
    fun observeCommunityRoutes(): Flow<List<CommunityRouteItem>> = callbackFlow {
        val db = runCatching { Firebase.firestore("saddlemate-db") }.getOrNull()
        if (db == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val reg = db.collection("communityRoutes")
            .limit(50)
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    val rideId = doc.getString("rideId") ?: doc.id
                    val uid = doc.getString("uid") ?: ""
                    val author = doc.getString("authorLabel") ?: "Community"
                    val name = doc.getString("name")?.ifBlank { "Community-Ritt" } ?: "Community-Ritt"
                    val dist = doc.getDouble("distanceMeters") ?: 0.0
                    val created = doc.getLong("createdAtMillis") ?: 0L
                    val ptsStr = doc.getString("points") ?: return@mapNotNull null
                    val pts = parseEncodedPoints(ptsStr)
                    if (pts.size < 2) return@mapNotNull null
                    CommunityRouteItem(
                        id = "comm-$rideId",
                        uid = uid,
                        authorLabel = author,
                        name = name,
                        distanceMeters = dist,
                        points = pts,
                        createdAtMillis = created,
                    )
                }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /**
     * One-shot fetch of community pins and community routes within [radiusKm] of [center].
     * Used once at startup (or when the rider explicitly confirms a region update) so we only
     * pull relevant nearby trails/pins instead of downloading the whole country.
     */
    suspend fun fetchNearbyCommunityData(
        center: GeoPoint,
        radiusKm: Double = com.example.saddlemate.domain.RegionGeo.NEARBY_RADIUS_KM,
    ): Pair<List<CommunityRouteItem>, List<RideEventEntity>> = withContext(Dispatchers.IO) {
        val routes = runCatching {
            val db = Firebase.firestore("saddlemate-db")
            val snap = db.collection("communityRoutes").limit(100).get().await()
            snap.documents.mapNotNull { doc ->
                val rideId = doc.getString("rideId") ?: doc.id
                val uid = doc.getString("uid") ?: ""
                val author = doc.getString("authorLabel") ?: "Community"
                val name = doc.getString("name")?.ifBlank { "Community-Ritt" } ?: "Community-Ritt"
                val dist = doc.getDouble("distanceMeters") ?: 0.0
                val created = doc.getLong("createdAtMillis") ?: 0L
                val ptsStr = doc.getString("points") ?: return@mapNotNull null
                val pts = parseEncodedPoints(ptsStr)
                val first = pts.firstOrNull() ?: return@mapNotNull null
                if (pts.size < 2) return@mapNotNull null
                if (com.example.saddlemate.domain.RegionGeo.distanceKm(center.lat, center.lon, first.lat, first.lon) > radiusKm) {
                    return@mapNotNull null
                }
                CommunityRouteItem(
                    id = "comm-$rideId",
                    uid = uid,
                    authorLabel = author,
                    name = name,
                    distanceMeters = dist,
                    points = pts,
                    createdAtMillis = created,
                )
            }
        }.getOrDefault(emptyList())

        val pins = runCatching {
            val db = Firebase.firestore("saddlemate-db")
            val snap = db.collection("communityPins").limit(200).get().await()
            snap.documents.mapNotNull { doc ->
                val lat = doc.getDouble("lat") ?: return@mapNotNull null
                val lon = doc.getDouble("lon") ?: return@mapNotNull null
                if (com.example.saddlemate.domain.RegionGeo.distanceKm(center.lat, center.lon, lat, lon) > radiusKm) {
                    return@mapNotNull null
                }
                val timeMillis = doc.getLong("timeMillis") ?: 0L
                val type = doc.getString("type") ?: "NOTE"
                val label = doc.getString("label") ?: return@mapNotNull null
                val note = doc.getString("note") ?: ""
                val pinId = doc.getLong("pinId") ?: (doc.id.hashCode().toLong() and 0x7fffffffL)
                RideEventEntity(
                    id = pinId,
                    rideId = "community-pins",
                    lat = lat,
                    lon = lon,
                    timeMillis = timeMillis,
                    type = type,
                    label = label,
                    note = note,
                    source = "COMMUNITY",
                )
            }
        }.getOrDefault(emptyList())

        routes to pins
    }

    suspend fun syncAll(
        tickets: List<FeedbackNoteEntity>,
        rides: List<RideEntity>,
        horses: List<Horse> = emptyList(),
        pins: List<RideEventEntity> = emptyList(),
    ): SyncSummary = withContext(Dispatchers.IO) {
        runCatching {
            val (uid, _) = ensureUid()
            val db = Firebase.firestore("saddlemate-db")
            val userDoc = db.collection("users").document(uid)

            var ticketCount = 0
            var rideCount = 0
            var horseCount = 0
            var pinCount = 0

            if (horses.isNotEmpty()) {
                val batch = db.batch()
                horses.forEach { horse ->
                    val docRef = userDoc.collection("horses").document(horse.id)
                    batch.set(docRef, buildHorseMap(uid, horse))
                }
                batch.commit().await()
                horseCount = horses.size
            }

            if (tickets.isNotEmpty()) {
                val batch = db.batch()
                tickets.forEach { note ->
                    val docId = note.id.toString()
                    val payload = buildTicketMap(uid, note)
                    batch.set(userDoc.collection("feedbackTickets").document(docId), payload)
                    batch.set(db.collection("backlogTickets").document("${uid}_$docId"), payload)
                }
                batch.commit().await()
                ticketCount = tickets.size
            }

            if (rides.isNotEmpty()) {
                val batch = db.batch()
                rides.forEach { ride ->
                    val docRef = userDoc.collection("rideSessions").document(ride.id)
                    batch.set(docRef, buildRideMap(uid, ride))
                }
                batch.commit().await()
                rideCount = rides.size
            }

            if (pins.isNotEmpty()) {
                val batch = db.batch()
                pins.forEach { pin ->
                    val docId = if (pin.id > 0L) pin.id.toString() else "${pin.timeMillis}"
                    val payload = buildPinMap(uid, pin)
                    batch.set(userDoc.collection("mapPins").document(docId), payload)
                    batch.set(db.collection("communityPins").document("${uid}_$docId"), payload)
                }
                batch.commit().await()
                pinCount = pins.size
            }

            SyncSummary(
                ok = true,
                message = "Automatisch in Firestore gespeichert ($ticketCount User-Stories, $pinCount Pins, $rideCount Ritte).",
                ticketsSynced = ticketCount,
                ridesSynced = rideCount,
                horsesSynced = horseCount,
                pinsSynced = pinCount,
            )
        }.getOrElse { err ->
            SyncSummary(
                ok = false,
                message = "Offline gespeichert (Cloud-Sync folgt automatisch): ${err.message ?: "Netzwerk"}",
            )
        }
    }

    companion object {
        fun buildHorseMap(uid: String, h: Horse): Map<String, Any> = mapOf(
            "uid" to uid,
            "horseId" to h.id.take(128),
            "name" to h.name.take(80).ifBlank { "Pferd" },
            "ageYears" to h.ageYears.coerceIn(0, 60),
            "hasLaminitisHistory" to h.hasLaminitisHistory,
            "kmSinceFarrier" to h.kmSinceFarrier.coerceAtLeast(0.0),
            "farrierIntervalKm" to h.farrierIntervalKm.coerceAtLeast(1.0),
            "breed" to h.breed.take(80),
            "weightKg" to h.weightKg.coerceAtLeast(0.0),
            "heightCm" to h.heightCm.coerceAtLeast(0),
            "notes" to h.notes.take(1000),
        )

        fun buildPinMap(uid: String, pin: RideEventEntity): Map<String, Any> = mapOf(
            "uid" to uid,
            "pinId" to pin.id.coerceAtLeast(0L),
            "lat" to pin.lat.coerceIn(-90.0, 90.0),
            "lon" to pin.lon.coerceIn(-180.0, 180.0),
            "timeMillis" to pin.timeMillis.coerceAtLeast(0L),
            "type" to pin.type.take(64).ifBlank { "NOTE" },
            "label" to pin.label.take(200).ifBlank { "Hinweis" },
            "note" to pin.note.take(500),
            "source" to pin.source.take(32).ifBlank { "MANUAL" },
        )

        fun buildTicketMap(uid: String, note: FeedbackNoteEntity): Map<String, Any> {
            val story = note.userStory.ifBlank { FeedbackStoryFormatter.buildUserStory(note.text) }
            val priorityScore = when (note.priority) {
                "HIGH" -> 9
                "MEDIUM" -> 5
                else -> 2
            }
            val pipelineStatus = when (note.status) {
                "BACKLOG" -> "backlog_ranked"
                "IN_PROGRESS" -> "in_automated_dev"
                "DONE" -> "shipped_ota"
                else -> "new_triage"
            }
            return mapOf(
                "uid" to uid,
                "localId" to note.id,
                "title" to note.text.take(80),
                "technicalSpec" to story.take(2000),
                "category" to "ux_improvement",
                "impactScore" to priorityScore,
                "complexityScore" to 3,
                "pipelineStatus" to pipelineStatus,
                "createdAtMillis" to note.createdAtMillis,
            )
        }

        fun buildRideMap(uid: String, r: RideEntity): Map<String, Any> {
            val durSec = (r.durationMs / 1000L).toInt().coerceAtLeast(0)
            return mapOf(
                "uid" to uid,
                "rideId" to r.id,
                "horseId" to r.horseId,
                "startedAtMillis" to r.startedAtMillis,
                "totalDurationSec" to durSec,
                "movingDurationSec" to durSec,
                "distanceMeters" to r.distanceMeters,
                "avgSpeedKmh" to r.averageSpeedKmh,
                "maxSpeedKmh" to r.maxSpeedKmh,
                "elevationGainM" to r.ascentM,
                "elevationLossM" to r.descentM,
                "riderCalories" to r.riderCalories,
                "horseEnergyMcal" to (r.horseCalories / 1000.0),
                "welfareScore" to r.welfareScore,
                "tendonLoad" to r.tendonLoad,
                "avgHorseHrBpm" to r.avgHorseHrBpm.coerceAtLeast(0),
                "maxHorseHrBpm" to r.maxHorseHrBpm.coerceAtLeast(0),
                "recoveryHr2MinBpm" to r.recoveryHr2MinBpm.coerceAtLeast(0),
                "name" to r.name.take(120),
                "note" to r.note.take(500),
            )
        }

        fun buildCommunityRouteMap(
            uid: String,
            authorLabel: String,
            r: RideEntity,
            points: List<GeoPoint>,
        ): Map<String, Any> {
            // Downsample to at most 80 points so the encoded track always stays < 2500 chars
            val step = (points.size / 80).coerceAtLeast(1)
            val sampled = points.filterIndexed { idx, _ -> idx % step == 0 || idx == points.lastIndex }
            val encoded = sampled.joinToString(";") { p ->
                String.format(java.util.Locale.US, "%.5f,%.5f", p.lat, p.lon)
            }.take(4000)
            return mapOf(
                "uid" to uid,
                "rideId" to r.id.take(128),
                "authorLabel" to authorLabel.take(60).ifBlank { "Reiter" },
                "name" to r.name.ifBlank { "Geteilte Reitroute" }.take(120),
                "distanceMeters" to r.distanceMeters.coerceAtLeast(0.0),
                "points" to encoded,
                "createdAtMillis" to r.startedAtMillis.coerceAtLeast(0L),
            )
        }

        fun parseEncodedPoints(encoded: String): List<GeoPoint> =
            encoded.split(';').mapNotNull { pair ->
                val parts = pair.split(',')
                if (parts.size != 2) return@mapNotNull null
                val lat = parts[0].toDoubleOrNull() ?: return@mapNotNull null
                val lon = parts[1].toDoubleOrNull() ?: return@mapNotNull null
                GeoPoint(lat, lon, 0L)
            }
    }
}
