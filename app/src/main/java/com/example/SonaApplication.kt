package com.example

import android.app.Application
import com.example.data.local.SonaDatabase
import com.example.data.media.AudioScannerRepository
import com.example.data.media.PlaylistRepository
import com.example.data.preferences.SettingsRepository
import com.example.player.AudioEqualizerController
import com.example.player.PlayerControllerManager

class SonaApplication : Application() {

    val database: SonaDatabase by lazy { SonaDatabase.getInstance(this) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
    val audioScannerRepository: AudioScannerRepository by lazy { AudioScannerRepository(this) }
    val playlistRepository: PlaylistRepository by lazy { PlaylistRepository(database.playlistDao()) }
    val equalizerController: AudioEqualizerController by lazy { AudioEqualizerController() }
    val playerControllerManager: PlayerControllerManager by lazy { PlayerControllerManager(this) }

    override fun onCreate() {
        super.onCreate()
        playerControllerManager.connect()
    }
}
