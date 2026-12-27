package com.egerony.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.egerony.app.push.CallNotifications
import com.egerony.app.push.NotificationChannels

class KoobkitApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.egerony.app.core.util.CrashReporter.install(this)
        com.egerony.app.core.theme.ThemeState.init(this)
        com.egerony.app.core.i18n.LangState.init(this)
        container = AppContainer(applicationContext)
        NotificationChannels.create(this)
        CallNotifications.createChannels(this)
        // "app is in front" = at least one activity is started; the call manager rings from the app (not the notification) then
        registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(activity: Activity) {
                started++
                container.callManager.appInForeground = true
            }

            override fun onActivityStopped(activity: Activity) {
                started = (started - 1).coerceAtLeast(0)
                if (started == 0) container.callManager.appInForeground = false
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    /** Pictures (avatars, logos) stay on the phone and are reused when offline. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .respectCacheHeaders(false)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(filesDir.resolve("image_cache")) // filesDir: Android does not clear it when space runs low
                .maxSizeBytes(150L * 1024 * 1024)
                .build()
        }
        .build()
}
