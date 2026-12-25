package com.scanni.app

import android.app.Application
import android.os.StrictMode
import androidx.work.Configuration
import com.scanni.app.di.AppGraph
import com.scanni.app.vision.VisionRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ScanniApplication : Application(), Configuration.Provider {

    val graph: AppGraph by lazy { AppGraph(this) }

    override fun onCreate() {
        super.onCreate()
        // Debug-only: surface accidental main-thread disk/network and leaked
        // Closeable/SQLite objects in logcat. penaltyLog never crashes the app.
        if (BuildConfig.DEBUG) enableStrictMode()
        // Both take a moment and are needed by the first camera frame. PdfBox loads
        // itself when a PDF is first made.
        graph.appScope.launch(Dispatchers.IO) {
            VisionRuntime.init()
            graph.documentDetector.warmUp()
        }
    }

    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectAll()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build(),
        )
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(graph.workerFactory)
            .build()
}
