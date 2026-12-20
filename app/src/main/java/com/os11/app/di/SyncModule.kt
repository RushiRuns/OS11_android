package com.os11.app.di

import com.os11.app.data.sync.AppBlobPortProvider
import com.os11.app.data.sync.AppOnScreen
import com.os11.app.data.sync.AppScopeManualSync
import com.os11.app.data.sync.AttachmentFiles
import com.os11.app.data.sync.BlobPortProvider
import com.os11.app.data.sync.DefaultQueueSnapshot
import com.os11.app.data.sync.DefaultSyncNow
import com.os11.app.data.sync.InMemoryResyncRequests
import com.os11.app.data.sync.LiveConnection
import com.os11.app.data.sync.LiveSessions
import com.os11.app.data.sync.ManualSync
import com.os11.app.data.sync.NetworkEvents
import com.os11.app.data.sync.OutboxMaintenance
import com.os11.app.data.sync.OutboxWatch
import com.os11.app.data.sync.PeerStoreFactory
import com.os11.app.data.sync.PrefsSnapshotMarks
import com.os11.app.data.sync.PrefsSyncStatusStore
import com.os11.app.data.sync.QueueSnapshot
import com.os11.app.data.sync.RecordingSyncNow
import com.os11.app.data.sync.ResyncRequests
import com.os11.app.data.sync.RoomOutboxMaintenance
import com.os11.app.data.sync.RoomOutboxWatch
import com.os11.app.data.sync.RoomPeerStoreFactory
import com.os11.app.data.sync.SnapshotMarks
import com.os11.app.data.sync.StorageAttachmentFiles
import com.os11.app.data.sync.SyncActivity
import com.os11.app.data.sync.SyncArrivals
import com.os11.app.data.sync.SyncNow
import com.os11.app.data.sync.SyncScheduler
import com.os11.app.data.sync.SyncStatusStore
import com.os11.app.data.sync.UnmeteredNetwork
import com.os11.app.data.sync.pairing.DefaultPairedDesktopStore
import com.os11.app.data.sync.pairing.DesktopLocator
import com.os11.app.data.sync.pairing.LanTransportFactory
import com.os11.app.data.sync.pairing.LocalIdentityOwnDevice
import com.os11.app.data.sync.pairing.LocateDesktop
import com.os11.app.data.sync.pairing.OwnDevice
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.app.data.sync.pairing.PairingService
import com.os11.app.data.sync.pairing.QrPairing
import com.os11.app.data.sync.pairing.TransportFactory
import com.os11.app.platform.network.ConnectivityNetworkEvents
import com.os11.app.platform.network.DesktopDiscovery
import com.os11.app.platform.network.NsdDesktopDiscovery
import com.os11.app.platform.startup.AppScreenState
import com.os11.app.platform.work.RefreshAfterSync
import com.os11.app.platform.work.WorkManagerSyncScheduler
import com.os11.domain.time.Clock
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Pairing and syncing with a desktop (Phase 5, S2c to S2f). Nothing connects until a code is scanned. */
@Module
@InstallIn(SingletonComponent::class)
@Suppress("TooManyFunctions") // a list of bindings
abstract class SyncModule {
    @Binds
    abstract fun bindPairedDesktopStore(impl: DefaultPairedDesktopStore): PairedDesktopStore

    @Binds
    abstract fun bindQrPairing(impl: PairingService): QrPairing

    @Binds
    abstract fun bindOwnDevice(impl: LocalIdentityOwnDevice): OwnDevice

    @Binds
    abstract fun bindTransportFactory(impl: LanTransportFactory): TransportFactory

    @Binds
    abstract fun bindDesktopDiscovery(impl: NsdDesktopDiscovery): DesktopDiscovery

    @Binds
    abstract fun bindLocateDesktop(impl: DesktopLocator): LocateDesktop

    @Binds
    abstract fun bindPeerStoreFactory(impl: RoomPeerStoreFactory): PeerStoreFactory

    @Binds
    abstract fun bindQueueSnapshot(impl: DefaultQueueSnapshot): QueueSnapshot

    @Binds
    abstract fun bindSnapshotMarks(impl: PrefsSnapshotMarks): SnapshotMarks

    @Binds
    abstract fun bindResyncRequests(impl: InMemoryResyncRequests): ResyncRequests

    @Binds
    abstract fun bindOutboxMaintenance(impl: RoomOutboxMaintenance): OutboxMaintenance

    @Binds
    abstract fun bindAttachmentFiles(impl: StorageAttachmentFiles): AttachmentFiles

    @Binds
    abstract fun bindBlobPortProvider(impl: AppBlobPortProvider): BlobPortProvider
}

/** Syncing by itself in the background, and what it records (Phase 5, S2f). */
@Module
@InstallIn(SingletonComponent::class)
abstract class SyncBackgroundModule {
    @Binds
    abstract fun bindSyncActivity(impl: DefaultSyncNow): SyncActivity

    @Binds
    abstract fun bindSyncStatusStore(impl: PrefsSyncStatusStore): SyncStatusStore

    @Binds
    abstract fun bindOutboxWatch(impl: RoomOutboxWatch): OutboxWatch

    @Binds
    abstract fun bindNetworkEvents(impl: ConnectivityNetworkEvents): NetworkEvents

    @Binds
    abstract fun bindSyncScheduler(impl: WorkManagerSyncScheduler): SyncScheduler

    @Binds
    abstract fun bindManualSync(impl: AppScopeManualSync): ManualSync

    companion object {
        /** Every sync, by hand or in the background, goes through here so its outcome is recorded (S2f). */
        @Provides
        @Singleton
        fun provideSyncNow(sync: DefaultSyncNow, status: SyncStatusStore, clock: Clock): SyncNow =
            RecordingSyncNow(sync, status, clock)
    }
}

/** The connection that stays while the app is on screen (`LiveSync`). */
@Module
@InstallIn(SingletonComponent::class)
abstract class LiveSyncModule {
    @Binds
    abstract fun bindLiveSessions(impl: DefaultSyncNow): LiveSessions

    @Binds
    abstract fun bindLiveConnection(impl: DefaultSyncNow): LiveConnection

    @Binds
    abstract fun bindAppOnScreen(impl: AppScreenState): AppOnScreen

    @Binds
    abstract fun bindUnmeteredNetwork(impl: ConnectivityNetworkEvents): UnmeteredNetwork

    @Binds
    abstract fun bindSyncArrivals(impl: RefreshAfterSync): SyncArrivals
}
