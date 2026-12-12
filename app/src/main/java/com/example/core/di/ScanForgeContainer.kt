package com.example.core.di

import android.content.Context
import com.example.R
import com.example.core.cloud.CloudSyncRepository
import com.example.core.data.DocumentRepository
import com.example.core.data.ScanSessionStore
import com.example.core.database.ScanForgeDatabase
import com.example.core.firebase.GeminiAiRepository
import com.example.core.pdf.PdfEngine
import com.example.core.security.AppLockManager
import com.google.firebase.firestore.FirebaseFirestore

class ScanForgeContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: ScanForgeDatabase by lazy { ScanForgeDatabase.getInstance(appContext) }
    val documentRepository: DocumentRepository by lazy {
        DocumentRepository(appContext, database.documentDao())
    }
    val scanSessionStore: ScanSessionStore by lazy { ScanSessionStore() }
    val pdfEngine: PdfEngine by lazy { PdfEngine(appContext) }
    val geminiAiRepository: GeminiAiRepository by lazy { GeminiAiRepository() }
    val appLockManager: AppLockManager by lazy { AppLockManager(appContext) }

    val firestoreDb: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    }
    val cloudSyncRepository: CloudSyncRepository by lazy {
        CloudSyncRepository(firestoreDb)
    }
}
