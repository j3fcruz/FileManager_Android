package com.patronhubdevs.filemanager.core.security

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SecurityModule {
    @Provides @Singleton
    fun cipher(): SecretCipher = KeystoreSecretCipher("phd_master_v1")

    @Provides @Singleton
    fun credentials(@ApplicationContext c: Context, cipher: SecretCipher) = CredentialStore.create(c, cipher)

    @Provides @Singleton
    fun pin(@ApplicationContext c: Context, cipher: SecretCipher) =
        PinManager(File(c.noBackupFilesDir, "security/pin.bin"), cipher)

    @Provides @Singleton
    fun recovery(@ApplicationContext c: Context, cipher: SecretCipher) =
        RecoveryCodeManager(File(c.noBackupFilesDir, "security/recovery.bin"), cipher)

    @Provides @Singleton
    fun pinReset(pin: PinManager, recovery: RecoveryCodeManager) = PinReset(pin, recovery)

    @Provides @Singleton
    fun vault(@ApplicationContext c: Context, cipher: SecretCipher) =
        PrivateVault(File(c.filesDir, "vault"), File(c.noBackupFilesDir, "security/vault.key"), cipher)

    @Provides @Singleton fun settings(@ApplicationContext c: Context) = SettingsRepository(c)
    @Provides @Singleton fun lockState() = AppLockState()
}
