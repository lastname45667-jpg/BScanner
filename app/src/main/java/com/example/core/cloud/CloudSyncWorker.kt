package com.example.core.cloud

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.data.DocumentRepository
import com.example.core.database.ScanForgeDatabase
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first

class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (Firebase.auth.currentUser == null) {
            return Result.success()
        }
        val db = ScanForgeDatabase.getInstance(applicationContext)
        val docRepo = DocumentRepository(applicationContext, db.documentDao())
        val cloudRepo = CloudSyncRepository(applicationContext)

        val foldersMap = docRepo.folders.first().associateBy { it.id }
        val docs = docRepo.getAllDocumentsOnce()
        for (doc in docs) {
            val folderName = doc.document.folderId?.let { foldersMap[it]?.name }
            cloudRepo.syncLocalDocument(doc, folderName).onSuccess { cloudId ->
                docRepo.markDocumentSynced(doc.document.id, cloudId)
            }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "scanforge_cloud_sync"

        fun enqueueNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<CloudSyncWorker>().build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, req)
        }
    }
}
