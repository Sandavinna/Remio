package com.remio.app

import android.app.Application
import androidx.room.Room
import com.google.firebase.FirebaseApp
import com.remio.app.data.RemioDatabase

class RemioApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // Initialise Firebase first so FirebaseAuth.getInstance() never throws
        // "Default FirebaseApp is not initialized in this process".
        FirebaseApp.initializeApp(this)
    }

    val database: RemioDatabase by lazy {
        Room.databaseBuilder(applicationContext, RemioDatabase::class.java, "remio.db")
            .fallbackToDestructiveMigration()
            .build()
    }
}
