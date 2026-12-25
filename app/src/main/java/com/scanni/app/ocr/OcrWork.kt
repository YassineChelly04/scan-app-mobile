package com.scanni.app.ocr

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.scanni.app.domain.model.OcrScript
import com.scanni.app.domain.ocr.OcrScheduler
import com.scanni.app.domain.usecase.RunOcrUseCase

/** Background text recognition for one document. */
class OcrWorker(
    appContext: Context,
    params: WorkerParameters,
    private val runOcr: RunOcrUseCase,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val documentId = inputData.getString(KEY_DOCUMENT_ID) ?: return Result.failure()
        val script = inputData.getString(KEY_SCRIPT)?.let { name -> OcrScript.entries.firstOrNull { it.name == name } }
        val ok = runCatching { runOcr(documentId, script) }.getOrDefault(false)
        return when {
            ok -> Result.success()
            runAttemptCount < MAX_ATTEMPTS -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        const val KEY_DOCUMENT_ID = "documentId"
        const val KEY_SCRIPT = "script"
        private const val MAX_ATTEMPTS = 2

        fun uniqueName(documentId: String) = "ocr_$documentId"
    }
}

class OcrWorkerFactory(
    private val runOcrProvider: () -> RunOcrUseCase,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        OcrWorker::class.java.name -> OcrWorker(appContext, workerParameters, runOcrProvider())
        else -> null
    }
}

class WorkManagerOcrScheduler(private val context: Context) : OcrScheduler {
    override fun scheduleDocument(documentId: String, script: OcrScript?) {
        val request = OneTimeWorkRequestBuilder<OcrWorker>()
            .setInputData(workDataOf(OcrWorker.KEY_DOCUMENT_ID to documentId, OcrWorker.KEY_SCRIPT to script?.name))
            .build()
        // REPLACE (not APPEND_OR_REPLACE): the latest scan/edit supersedes an older,
        // possibly-failed pass for this document instead of chaining behind it — a
        // failed chain would cancel the appended work and skip recognition entirely.
        WorkManager.getInstance(context).enqueueUniqueWork(
            OcrWorker.uniqueName(documentId),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    override fun cancelDocument(documentId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(OcrWorker.uniqueName(documentId))
    }
}
