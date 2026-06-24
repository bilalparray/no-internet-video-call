package com.offlinevideocall.di

import com.offlinevideocall.data.repository.CallRepositoryImpl
import com.offlinevideocall.data.repository.ConnectionRepositoryImpl
import com.offlinevideocall.domain.repository.CallRepository
import com.offlinevideocall.domain.repository.ConnectionRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds repository implementations to their domain interfaces. All managers (WiFiDirectManager,
 * SignalingManager, EncryptionManager, WebRTCManager, AudioRouteManager, UserPreferences) are
 * provided automatically through their @Inject @Singleton constructors.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindConnectionRepository(impl: ConnectionRepositoryImpl): ConnectionRepository

    @Binds
    @Singleton
    abstract fun bindCallRepository(impl: CallRepositoryImpl): CallRepository
}
