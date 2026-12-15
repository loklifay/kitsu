package dev.loklifay.kitsu.di

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import coil3.ImageLoader
import coil3.memory.MemoryCache
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.loklifay.kitsu.domain.service.DecodeBudget
import dev.loklifay.kitsu.domain.service.DeviceDecodeBudget
import dev.loklifay.kitsu.util.CalendarDays
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.ElapsedClock
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.SystemCalendarDays
import dev.loklifay.kitsu.util.WallClock
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /** Injectable so a test can run the same code on its own scheduler. */
    @Provides
    @Singleton
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @Singleton
    fun provideWallClock(): WallClock = WallClock { System.currentTimeMillis() }

    @Provides
    @Singleton
    fun provideElapsedClock(): ElapsedClock = ElapsedClock { SystemClock.elapsedRealtime() }

    @Provides
    @Singleton
    fun provideCalendarDays(days: SystemCalendarDays): CalendarDays = days

    @Provides
    @Singleton
    fun provideDecodeBudget(budget: DeviceDecodeBudget): DecodeBudget = budget

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            // A corrupted file fails every read; the store starts over.
            corruptionHandler = ReplaceFileCorruptionHandler { error ->
                KitsuLog.e("DataStore", "Preferences file was corrupt and has been reset", error)
                emptyPreferences()
            },
        ) {
            context.preferencesDataStoreFile(Constants.DATASTORE_NAME)
        }

    /**
     * The process's only loader, handed to Coil's singleton. No disk cache: Coil fills it only from the
     * network fetcher, and every model is a local file.
     */
    @Provides
    @Singleton
    fun provideImageLoader(@ApplicationContext context: Context): ImageLoader = ImageLoader.Builder(context)
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context, 0.25)
                .build()
        }
        .diskCache(null)
        .build()
}
