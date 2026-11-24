package com.focustelehealth.app.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Handles opt-in synchronization of daily summary statistics to Cloud Firestore.
 *
 * Strict Privacy Rules:
 * 1. Raw camera frames, facial images, and raw biometric streams are NEVER uploaded.
 * 2. Only minimal non-diagnostic daily aggregates are synced after explicit consent.
 * 3. Scoped strictly to the authenticated user's document tree.
 */
class FirestoreSyncManager {

    suspend fun syncDailySummary(
        dateString: String,
        avgPulse: Int?,
        avgHrv: Int?,
        avgBreathingRate: Int?,
        totalObservations: Int
    ): Boolean {
        val currentUser = FirebaseAuth.getInstance().currentUser ?: return false

        val summaryData = mapOf(
            "date" to dateString,
            "avgPulseBpm" to avgPulse,
            "avgHrvRmssdMs" to avgHrv,
            "avgBreathingRateBpm" to avgBreathingRate,
            "totalObservations" to totalObservations,
            "syncedAt" to System.currentTimeMillis()
        )

        return try {
            FirebaseFirestore.getInstance()
                .collection("users")
                .document(currentUser.uid)
                .collection("daily_summaries")
                .document(dateString)
                .set(summaryData)
                .await()
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun deleteAllSyncedData(): Boolean {
        val currentUser = FirebaseAuth.getInstance().currentUser ?: return true
        return try {
            val summaries = FirebaseFirestore.getInstance()
                .collection("users")
                .document(currentUser.uid)
                .collection("daily_summaries")
                .get()
                .await()

            for (doc in summaries.documents) {
                doc.reference.delete().await()
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
