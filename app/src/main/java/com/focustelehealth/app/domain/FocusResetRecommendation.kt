package com.focustelehealth.app.domain

/**
 * Contextual, safe focus-reset actions.
 * Avoids medical claims and suggests simple restorative activities.
 */
object FocusResetRecommendation {

    data class Recommendation(
        val title: String,
        val durationMinutes: Int,
        val description: String,
        val iconType: String
    )

    fun getRecommendationsForState(stressRating: String, energyRating: String): List<Recommendation> {
        val list = mutableListOf<Recommendation>()

        list.add(
            Recommendation(
                title = "20-20-20 Visual Break",
                durationMinutes = 1,
                description = "Look at an object 20 feet away for 20 seconds to relax eye muscles.",
                iconType = "eye"
            )
        )
        list.add(
            Recommendation(
                title = "Relaxed Paced Breathing",
                durationMinutes = 3,
                description = "Inhale gently for 4 seconds, exhale for 6 seconds without forced breath-holding.",
                iconType = "air"
            )
        )
        list.add(
            Recommendation(
                title = "Hydration & Posture Reset",
                durationMinutes = 2,
                description = "Stand up, stretch your shoulders, and drink a glass of water.",
                iconType = "water_drop"
            )
        )

        return list
    }
}
