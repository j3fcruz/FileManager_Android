package com.patronhubdevs.filemanager.core.filesystem

import android.content.Context
import com.patronhubdevs.filemanager.core.database.FileMetaRepository
import com.patronhubdevs.filemanager.core.database.TrashDao
import com.patronhubdevs.filemanager.core.filesystem.ops.OperationCoordinator
import com.patronhubdevs.filemanager.core.filesystem.archive.ZipEngine
import com.patronhubdevs.filemanager.core.filesystem.ops.FileOperations
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class IoDispatcher

@Module
@InstallIn(SingletonComponent::class)
object FilesystemModule {
    @Provides @IoDispatcher fun io(): CoroutineDispatcher = Dispatchers.IO

    @Provides @Singleton
    fun router(@ApplicationContext c: Context): BackendRouter =
        DefaultBackendRouter(LocalBackend(), SafBackend(c), MediaStoreBackend(c))

    @Provides @Singleton fun safPermissions(@ApplicationContext c: Context) = SafPermissionStore(c)
    @Provides @Singleton fun volumes(@ApplicationContext c: Context) = StorageVolumes(c)
    @Provides @Singleton fun allFiles(@ApplicationContext c: Context) = com.patronhubdevs.filemanager.core.filesystem.fullaccess.AllFilesAccess(c)
    @Provides @Singleton fun ops(r: BackendRouter) = FileOperations(r)
    @Provides @Singleton fun zip(r: BackendRouter) = ZipEngine(r)

    @Provides @Singleton
    fun directories(r: BackendRouter, @IoDispatcher io: CoroutineDispatcher, @ApplicationContext c: Context) =
        DirectoryRepository(r, io, c.packageName, android.os.Build.VERSION.SDK_INT)

    @Provides @Singleton
    fun trash(
        @ApplicationContext c: Context,
        dao: TrashDao,
        ops: FileOperations,
        @IoDispatcher io: CoroutineDispatcher,
    ) = TrashManager(File(c.filesDir, "trash"), dao, ops, io)

    @Provides @Singleton
    fun coordinator(
        ops: FileOperations,
        zip: ZipEngine,
        trash: TrashManager,
        meta: FileMetaRepository,
        @IoDispatcher io: CoroutineDispatcher,
    ) = OperationCoordinator(ops, zip, trash, meta, io)
}
