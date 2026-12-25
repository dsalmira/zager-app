package com.zager.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.zager.app.data.ZagerApiClient
import com.zager.app.data.ZagerLocalDb
import com.zager.app.data.ZagerPreferences
import com.zager.app.util.NotificationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class ZagerApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        prefs = ZagerPreferences(applicationContext)
        localDb = ZagerLocalDb(applicationContext)
        api = ZagerApiClient()
        NotificationHelper.ensureChannels(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "zager_image_cache"))
                    .maxSizeBytes(200L * 1024L * 1024L) // 200 MB persistent disk cache
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(160)
            .build()
    }

    companion object {
        lateinit var prefs: ZagerPreferences
            private set
        lateinit var localDb: ZagerLocalDb
            private set
        lateinit var api: ZagerApiClient
            private set

        @Volatile
        var isAppInForeground: Boolean = false

        @Volatile
        var activeChatFriendId: String? = null

        @Volatile
        var activeGroupId: String? = null

        val pendingOpenFriendId = MutableStateFlow<String?>(null)
        val pendingOpenGroupId = MutableStateFlow<String?>(null)
        val pendingAddUsername = MutableStateFlow<String?>(null)
        val pendingIncomingCall = MutableStateFlow<com.zager.app.data.IncomingCallOffer?>(null)
        val pendingAutoAnswerCallId = MutableStateFlow<String?>(null)
        val pendingIncomingCallDismiss = MutableStateFlow<String?>(null)
    }
}
