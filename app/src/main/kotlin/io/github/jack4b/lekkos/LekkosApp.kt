package io.github.jack4b.lekkos

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import io.github.jack4b.lekkos.diagnostics.CrashHandler
import io.github.jack4b.lekkos.diagnostics.DiagnosticsLog
import io.github.jack4b.lekkos.ui.components.AppIconFetcher
import io.github.jack4b.lekkos.ui.components.AppIconKeyer

class LekkosApp : Application(), SingletonImageLoader.Factory {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        val log = DiagnosticsLog()
        Thread.setDefaultUncaughtExceptionHandler(
            CrashHandler(AppGraph.crashDirectory(this), log, Thread.getDefaultUncaughtExceptionHandler()),
        )
        graph = AppGraph(this, log)
        graph.shizuku.start()
        graph.preflight.start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(AppIconKeyer())
            add(AppIconFetcher.Factory(packageManager))
        }
        .build()
}
