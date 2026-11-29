package dev.loklifay.kitsu.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ServiceComponent
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Bindings scoped to one media service instance; a fresh [ServiceComponent] is built for every service.
 */
@Module
@InstallIn(ServiceComponent::class)
object MediaServiceModule {

    /** Main-thread: Media3 calls belong on the application looper. */
    @Provides
    @ServiceScoped
    fun provideServiceScope(): CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main +
            CoroutineExceptionHandler { _, throwable ->
                KitsuLog.e(SERVICE_TAG, "service coroutine failed", throwable, category = ErrorCategory.PLAYBACK)
            },
    )
}

private const val SERVICE_TAG = "KitsuMediaService"
