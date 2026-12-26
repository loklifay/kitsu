package dev.loklifay.kitsu.di

import com.squareup.moshi.Moshi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.loklifay.kitsu.BuildConfig
import dev.loklifay.kitsu.data.remote.api.DeezerApi
import dev.loklifay.kitsu.data.remote.api.GitHubApi
import dev.loklifay.kitsu.data.remote.api.ITunesApi
import dev.loklifay.kitsu.data.remote.api.ListenBrainzApi
import dev.loklifay.kitsu.data.remote.api.LrclibApi
import dev.loklifay.kitsu.data.remote.api.MusicBrainzApi
import dev.loklifay.kitsu.data.remote.api.MusicBrainzRecordingApi
import dev.loklifay.kitsu.util.Constants
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LrclibRetrofit

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ListenBrainzRetrofit

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ITunesRetrofit

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DeezerRetrofit

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MusicBrainzRetrofit

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GitHubRetrofit

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideMoshi(): Moshi = Moshi.Builder().build()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        // The per-phase limits reset on every byte; this one caps a trickling download as a whole.
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    /** LRCLIB asks clients to name themselves; its server reads `Lrclib-Client` before `User-Agent`. */
    @Provides @Singleton @LrclibRetrofit
    fun provideLrclibRetrofit(client: OkHttpClient, moshi: Moshi): Retrofit {
        val named = client.newBuilder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("User-Agent", KITSU_USER_AGENT)
                        .header("Lrclib-Client", KITSU_USER_AGENT)
                        .build(),
                )
            }
            .build()
        return retrofit("https://lrclib.net/", named, moshi)
    }

    @Provides @Singleton
    fun provideLrclibApi(@LrclibRetrofit retrofit: Retrofit): LrclibApi = retrofit.create(LrclibApi::class.java)

    @Provides @Singleton @ListenBrainzRetrofit
    fun provideListenBrainzRetrofit(client: OkHttpClient, moshi: Moshi): Retrofit =
        retrofit("https://api.listenbrainz.org/", client, moshi)

    @Provides @Singleton
    fun provideListenBrainzApi(@ListenBrainzRetrofit retrofit: Retrofit): ListenBrainzApi =
        retrofit.create(ListenBrainzApi::class.java)

    @Provides @Singleton @ITunesRetrofit
    fun provideITunesRetrofit(client: OkHttpClient, moshi: Moshi): Retrofit =
        retrofit("https://itunes.apple.com/", client, moshi)

    @Provides @Singleton
    fun provideITunesApi(@ITunesRetrofit retrofit: Retrofit): ITunesApi = retrofit.create(ITunesApi::class.java)

    @Provides @Singleton @DeezerRetrofit
    fun provideDeezerRetrofit(client: OkHttpClient, moshi: Moshi): Retrofit =
        retrofit("https://api.deezer.com/", client, moshi)

    @Provides @Singleton
    fun provideDeezerApi(@DeezerRetrofit retrofit: Retrofit): DeezerApi = retrofit.create(DeezerApi::class.java)

    /** MusicBrainz refuses requests without a descriptive User-Agent; MusicBrainzThrottle keeps its 1 req/s. */
    @Provides @Singleton @MusicBrainzRetrofit
    fun provideMusicBrainzRetrofit(client: OkHttpClient, moshi: Moshi): Retrofit {
        val withUserAgent = client.newBuilder()
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", KITSU_USER_AGENT).build())
            }
            .build()
        return retrofit("https://musicbrainz.org/", withUserAgent, moshi)
    }

    @Provides @Singleton
    fun provideMusicBrainzApi(@MusicBrainzRetrofit retrofit: Retrofit): MusicBrainzApi =
        retrofit.create(MusicBrainzApi::class.java)

    @Provides @Singleton
    fun provideMusicBrainzRecordingApi(@MusicBrainzRetrofit retrofit: Retrofit): MusicBrainzRecordingApi =
        retrofit.create(MusicBrainzRecordingApi::class.java)

    @Provides @Singleton @GitHubRetrofit
    fun provideGitHubRetrofit(client: OkHttpClient, moshi: Moshi): Retrofit =
        retrofit("https://api.github.com/", client, moshi)

    @Provides @Singleton
    fun provideGitHubApi(@GitHubRetrofit retrofit: Retrofit): GitHubApi = retrofit.create(GitHubApi::class.java)

    private fun retrofit(baseUrl: String, client: OkHttpClient, moshi: Moshi): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
}

private const val CALL_TIMEOUT_SECONDS = 60L

private const val KITSU_USER_AGENT =
    "Kitsu/${BuildConfig.VERSION_NAME} ( ${Constants.REPOSITORY_URL} )"
