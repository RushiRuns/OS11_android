package com.os11.app.di

import com.os11.app.data.sync.DefaultSyncNow
import com.os11.app.data.sync.PeerStoreFactory
import com.os11.app.data.sync.RoomPeerStoreFactory
import com.os11.app.data.sync.SyncNow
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
import com.os11.app.platform.network.DesktopDiscovery
import com.os11.app.platform.network.NsdDesktopDiscovery
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Pairing with a desktop (Phase 5, S2c). Nothing here opens a connection until the person scans a code. */
@Module
@InstallIn(SingletonComponent::class)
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
    abstract fun bindSyncNow(impl: DefaultSyncNow): SyncNow
}
