package dev.loklifay.kitsu.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.loklifay.kitsu.data.repository.AlbumRepositoryImpl
import dev.loklifay.kitsu.data.repository.ArtistRepositoryImpl
import dev.loklifay.kitsu.data.repository.FolderRepositoryImpl
import dev.loklifay.kitsu.data.repository.LibraryFacetsRepositoryImpl
import dev.loklifay.kitsu.data.repository.PlaylistRepositoryImpl
import dev.loklifay.kitsu.data.repository.TrackOrderRepositoryImpl
import dev.loklifay.kitsu.data.repository.TrackRepositoryImpl
import dev.loklifay.kitsu.data.repository.TrackVisibilityRepositoryImpl
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.LibraryFacetsRepository
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.repository.TrackVisibilityRepository
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindTrackRepository(impl: TrackRepositoryImpl): TrackRepository

    @Binds
    @Singleton
    abstract fun bindTrackVisibilityRepository(impl: TrackVisibilityRepositoryImpl): TrackVisibilityRepository

    @Binds
    @Singleton
    abstract fun bindAlbumRepository(impl: AlbumRepositoryImpl): AlbumRepository

    @Binds
    @Singleton
    abstract fun bindArtistRepository(impl: ArtistRepositoryImpl): ArtistRepository

    @Binds
    @Singleton
    abstract fun bindFolderRepository(impl: FolderRepositoryImpl): FolderRepository

    @Binds
    @Singleton
    abstract fun bindPlaylistRepository(impl: PlaylistRepositoryImpl): PlaylistRepository

    @Binds
    @Singleton
    abstract fun bindLibraryFacetsRepository(impl: LibraryFacetsRepositoryImpl): LibraryFacetsRepository

    @Binds
    @Singleton
    abstract fun bindTrackOrderRepository(impl: TrackOrderRepositoryImpl): TrackOrderRepository
}
