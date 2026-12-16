package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.AdminConfig
import com.example.data.model.UsageLog
import com.example.data.model.UserProfile
import com.example.data.model.VideoProject
import com.example.data.model.VideoSlide
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun todayDateString(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    suspend fun ensureUserProfile(user: FirebaseUser, starterCredits: Long = 50L): Result<Unit> {
        val path = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val isBootstrappedAdmin = user.email.equals("shymji919@gmail.com", ignoreCase = true)
                val profile = UserProfile(
                    userId = uid,
                    displayName = user.displayName?.take(100)?.ifBlank { "Creator" } ?: "Creator",
                    email = user.email?.take(160)?.ifBlank { "creator@studymitra.app" } ?: "creator@studymitra.app",
                    photoUrl = user.photoUrl?.toString()?.take(600),
                    role = if (isBootstrappedAdmin) "admin" else "user",
                    credits = starterCredits.coerceIn(0L, 100L),
                    dailyVideosGenerated = 0L,
                    lastUsageDate = todayDateString(),
                    banned = false,
                    preferredLanguage = "bilingual",
                    darkMode = true
                )
                docRef.set(profile.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeAdminConfig(): Flow<AdminConfig> = flow {
        val path = "admin_config/global"
        emitAll(
            db.collection("admin_config").document("global")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            AdminConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: AdminConfig()
                    } else {
                        AdminConfig()
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    emit(AdminConfig())
                }
        )
    }

    fun observeProjects(userId: String): Flow<List<VideoProject>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "users/$userId/projects"
        emitAll(
            db.collection("users").document(userId).collection("projects")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSlides(userId: String, projectId: String): Flow<List<VideoSlide>> = flow {
        require(userId.isNotBlank() && projectId.isNotBlank()) { "IDs must not be blank" }
        val path = "users/$userId/projects/$projectId/slides"
        emitAll(
            db.collection("users").document(userId)
                .collection("projects").document(projectId)
                .collection("slides")
                .orderBy("orderIndex", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoSlide::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserUsageLogs(userId: String): Flow<List<UsageLog>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "usage_logs"
        emitAll(
            db.collection("usage_logs")
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UsageLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAllUsersAdmin(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAllUsageLogsAdmin(): Flow<List<UsageLog>> = flow {
        val uid = requireUserId()
        val path = "usage_logs"
        emitAll(
            db.collection("usage_logs")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UsageLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createProjectWithSlides(
        project: VideoProject,
        slides: List<VideoSlide>
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects"
        return try {
            val uid = requireUserId()
            val projCol = db.collection("users").document(uid).collection("projects")
            val projDoc = if (project.id.isNotBlank()) projCol.document(project.id) else projCol.document()
            path = projDoc.path

            val normalizedSlides = slides.mapIndexed { idx, s ->
                s.copy(orderIndex = idx.toLong(), userId = uid)
            }
            val totalEstSec = normalizedSlides.sumOf { it.durationSec }.coerceIn(0L, 3600L)
            val projPayload = project.copy(
                slideCount = normalizedSlides.size.toLong(),
                estimatedDurationSec = totalEstSec
            ).toCreateMap(uid)

            projDoc.set(projPayload).await()

            // Write slides in Firestore batch chunks (max 450 per batch)
            val slidesCol = projDoc.collection("slides")
            normalizedSlides.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { slide ->
                    val sDoc = if (slide.id.isNotBlank()) slidesCol.document(slide.id) else slidesCol.document()
                    batch.set(sDoc, slide.toCreateMap(uid))
                }
                batch.commit().await()
            }
            Result.success(projDoc.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProject(
        userId: String,
        projectId: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        val path = "users/$userId/projects/$projectId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(projectId.isNotBlank()) { "projectId must not be blank" }
            val payload = updates.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("users").document(userId)
                .collection("projects").document(projectId)
                .update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveSlide(
        userId: String,
        projectId: String,
        slide: VideoSlide
    ): Result<String> {
        val slidesPath = "users/$userId/projects/$projectId/slides"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val col = db.collection("users").document(userId)
                .collection("projects").document(projectId)
                .collection("slides")
            val docRef = if (slide.id.isNotBlank()) col.document(slide.id) else col.document()
            if (slide.id.isNotBlank()) {
                docRef.update(slide.toUpdateMap()).await()
            } else {
                docRef.set(slide.toCreateMap(uid)).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, slidesPath)
            Result.failure(e)
        }
    }

    suspend fun reorderSlides(
        userId: String,
        projectId: String,
        slides: List<VideoSlide>
    ): Result<Unit> {
        val path = "users/$userId/projects/$projectId/slides"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val col = db.collection("users").document(userId)
                .collection("projects").document(projectId)
                .collection("slides")
            slides.chunked(450).forEachIndexed { chunkIdx, chunk ->
                val batch = db.batch()
                chunk.forEachIndexed { idx, slide ->
                    val newOrder = (chunkIdx * 450 + idx).toLong()
                    if (slide.id.isNotBlank()) {
                        batch.update(
                            col.document(slide.id),
                            mapOf(
                                "orderIndex" to newOrder,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSlide(userId: String, projectId: String, slideId: String): Result<Unit> {
        val path = "users/$userId/projects/$projectId/slides/$slideId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(userId: String, projectId: String): Result<Unit> {
        val path = "users/$userId/projects/$projectId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val projDoc = db.collection("users").document(userId).collection("projects").document(projectId)
            val slideDocs = projDoc.collection("slides").get().await().documents
            slideDocs.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            projDoc.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserPreferences(userId: String, darkMode: Boolean, preferredLanguage: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            db.document(path).update(
                mapOf(
                    "darkMode" to darkMode,
                    "preferredLanguage" to preferredLanguage,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deductCreditsAndTrackDailyUsage(
        userId: String,
        creditsToSpend: Long,
        currentCredits: Long,
        currentDailyCount: Long,
        lastUsageDate: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val today = todayDateString()
            val newDaily = if (lastUsageDate == today) (currentDailyCount + 1L) else 1L
            val newCredits = (currentCredits - creditsToSpend).coerceAtLeast(0L)
            db.document(path).update(
                mapOf(
                    "credits" to newCredits,
                    "dailyVideosGenerated" to newDaily.coerceIn(0L, 500L),
                    "lastUsageDate" to today,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun logUsage(log: UsageLog): Result<Unit> {
        val path = "usage_logs"
        return try {
            val uid = requireUserId()
            val doc = db.collection("usage_logs").document()
            doc.set(log.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAdminConfig(config: AdminConfig): Result<Unit> {
        val path = "admin_config/global"
        return try {
            requireUserId()
            db.collection("admin_config").document("global")
                .set(config.toWriteMap())
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserByAdmin(
        targetUserId: String,
        credits: Long,
        role: String,
        banned: Boolean
    ): Result<Unit> {
        val path = "users/$targetUserId"
        return try {
            requireUserId()
            db.document(path).update(
                mapOf(
                    "credits" to credits.coerceIn(0L, 1000000L),
                    "role" to if (role == "admin") "admin" else "user",
                    "banned" to banned,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
