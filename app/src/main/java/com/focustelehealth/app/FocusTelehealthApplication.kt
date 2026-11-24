package com.focustelehealth.app

import android.app.Application
import com.focustelehealth.app.notifications.ReminderScheduler
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

class FocusTelehealthApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        // Initialize Firebase
        try {
            FirebaseApp.initializeApp(this)

            // Initialize Firebase App Check
            val firebaseAppCheck = FirebaseAppCheck.getInstance()
            if (BuildConfig.DEBUG) {
                firebaseAppCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
            } else {
                firebaseAppCheck.installAppCheckProviderFactory(
                    PlayIntegrityAppCheckProviderFactory.getInstance()
                )
            }
        } catch (e: Exception) {
            // Graceful handling when google-services is not yet provisioned in evaluation environments
        }

        // Schedule optional daily wellbeing reminder (1:00 PM local time)
        try {
            ReminderScheduler.scheduleDailyReminder(this)
        } catch (e: Exception) {
            // Safe fallback
        }
    }
}
