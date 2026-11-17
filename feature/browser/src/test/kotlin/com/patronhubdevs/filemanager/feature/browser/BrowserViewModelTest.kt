package com.patronhubdevs.filemanager.feature.browser

import androidx.lifecycle.SavedStateHandle
import com.patronhubdevs.filemanager.core.common.NavArg
import com.patronhubdevs.filemanager.core.database.FileMetaRepository
import com.patronhubdevs.filemanager.core.filesystem.BackendRouter
import com.patronhubdevs.filemanager.core.filesystem.DirectoryRepository
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.LocalBackend
import com.patronhubdevs.filemanager.core.filesystem.StorageBackend
import com.patronhubdevs.filemanager.core.filesystem.ops.FileOperations
import com.patronhubdevs.filemanager.core.filesystem.ops.OperationCoordinator
import com.patronhubdevs.filemanager.core.security.AppSettings
import com.patronhubdevs.filemanager.core.security.SettingsRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class BrowserViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var coordinator: OperationCoordinator
    private lateinit var root: File

    private val router = object : BackendRouter { val b = LocalBackend(); override fun backendFor(ref: FileRef): StorageBackend = b }

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        root = tmp.newFolder("root").also {
            File(it, "b.txt").writeText("b"); File(it, "a.txt").writeText("a"); File(it, ".hid").writeText("h")
            File(it, "dir").mkdirs(); File(it, "dir/inner.txt").writeText("i")
        }
        coordinator = mockk(relaxed = true) {
            every { running } returns MutableStateFlow(null)
            every { prompt } returns MutableStateFlow(null)
            every { lastResult } returns MutableStateFlow(null)
            every { copy(any(), any(), any()) } returns true
        }
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(settings: AppSettings = AppSettings()): BrowserViewModel {
        val repo = mockk<SettingsRepository> { every { this@mockk.settings } returns flowOf(settings) }
        val meta = mockk<FileMetaRepository>(relaxed = true) { every { observeFavorites() } returns flowOf(emptyList()) }
        return BrowserViewModel(
            SavedStateHandle(mapOf("ref" to NavArg.encode(root.absolutePath), "label" to NavArg.encode("Root"))),
            DirectoryRepository(router, dispatcher), FileOperations(router), coordinator, meta, repo, mockk(relaxed = true), dispatcher,
        )
    }

    @Test fun `lists folder with folders first and hides hidden files`() = runTest(dispatcher) {
        val v = vm(); backgroundScope.launch { v.state.collect {} }
        val s = v.state.value
        assertFalse(s.isLoading); assertEquals(listOf("dir", "a.txt", "b.txt"), s.items.map { it.name })
        assertEquals(listOf("Root"), s.breadcrumbs.map { it.label })
    }

    @Test fun `show hidden setting reveals dotfiles`() = runTest(dispatcher) {
        val v = vm(AppSettings(showHidden = true)); backgroundScope.launch { v.state.collect {} }
        assertTrue(v.state.value.items.any { it.name == ".hid" })
    }

    @Test fun `opening a folder updates breadcrumbs and back returns`() = runTest(dispatcher) {
        val v = vm(); backgroundScope.launch { v.state.collect {} }
        v.open(v.state.value.items.first { it.name == "dir" })
        assertEquals(listOf("Root", "dir"), v.state.value.breadcrumbs.map { it.label })
        assertEquals(listOf("inner.txt"), v.state.value.items.map { it.name })
        assertTrue(v.back())
        assertEquals(listOf("Root"), v.state.value.breadcrumbs.map { it.label })
        assertFalse("at the root, back must let the screen exit", v.back())
    }

    @Test fun `forward history works after back`() = runTest(dispatcher) {
        val v = vm(); backgroundScope.launch { v.state.collect {} }
        v.open(v.state.value.items.first { it.name == "dir" }); v.back(); v.forward()
        assertEquals("dir", v.state.value.title)
    }

    @Test fun `breadcrumb navigation jumps up`() = runTest(dispatcher) {
        val v = vm(); backgroundScope.launch { v.state.collect {} }
        v.open(v.state.value.items.first { it.name == "dir" }); v.goToCrumb(0)
        assertEquals(listOf("Root"), v.state.value.breadcrumbs.map { it.label })
    }

    @Test fun `long press selects, back clears selection before navigating`() = runTest(dispatcher) {
        val v = vm(); backgroundScope.launch { v.state.collect {} }
        val a = v.state.value.items.first { it.name == "a.txt" }
        v.toggleSelect(a); assertTrue(v.state.value.selectionMode)
        assertTrue(v.back()); assertFalse(v.state.value.selectionMode)
    }

    @Test fun `copy then paste delegates to coordinator with destination`() = runTest(dispatcher) {
        val v = vm(); backgroundScope.launch { v.state.collect {} }
        v.toggleSelect(v.state.value.items.first { it.name == "a.txt" }); v.copySelection()
        assertNotNull(v.state.value.clipboard); assertFalse(v.state.value.selectionMode)
        v.paste()
        verify { coordinator.copy(match { it.single().name == "a.txt" }, FileRef.local(root.absolutePath), any()) }
    }

    @Test fun `rename updates the filesystem and reports errors on collision`() = runTest(dispatcher) {
        val v = vm(); backgroundScope.launch { v.state.collect {} }
        v.rename(v.state.value.items.first { it.name == "a.txt" }, "b.txt")
        assertTrue(File(root, "a.txt").exists())
        assertNotNull(v.state.value.message)
        v.messageShown(); assertNull(v.state.value.message)
        v.rename(v.state.value.items.first { it.name == "a.txt" }, "c.txt")
        assertTrue(File(root, "c.txt").exists()); assertFalse(File(root, "a.txt").exists())
    }

    @Test fun `name query filters without touching disk`() = runTest(dispatcher) {
        val v = vm(); backgroundScope.launch { v.state.collect {} }
        v.setQuery("b."); assertEquals(listOf("b.txt"), v.state.value.items.map { it.name })
    }

    @Test fun `missing directory surfaces an error state`() = runTest(dispatcher) {
        root.deleteRecursively()
        val v = vm(); backgroundScope.launch { v.state.collect {} }
        assertNotNull(v.state.value.error)
    }

    @Test fun `long press then checkbox then tap drive the same selection state`() = runTest(dispatcher) {
        File(root, "a.txt").writeText("a"); File(root, "b.txt").writeText("b")
        val vm = vm(); backgroundScope.launch { vm.state.collect {} }
        val (a, b) = vm.state.value.items.let { it[0] to it[1] }
        vm.selectItem(a)                                   // long-press
        assertTrue(vm.state.value.selectionMode); assertEquals(1, vm.state.value.selection.count)
        vm.setChecked(b, true)                             // checkbox
        assertEquals(2, vm.state.value.selection.count)
        vm.toggleSelect(a)                                 // tap while selecting
        assertEquals(setOf(b.ref.value), vm.state.value.selection.ids)
        vm.setChecked(b, false)                            // untick last -> mode ends
        assertFalse(vm.state.value.selectionMode)
    }

    @Test fun `refresh keeps selection and navigation resets it`() = runTest(dispatcher) {
        File(root, "a.txt").writeText("a"); File(root, "dir").mkdirs()
        val vm = vm(); backgroundScope.launch { vm.state.collect {} }
        val a = vm.state.value.items.first { it.name == "a.txt" }
        vm.selectItem(a)
        vm.refresh()
        assertEquals(1, vm.state.value.selection.count)
        vm.open(vm.state.value.items.first { it.isDirectory })
        assertFalse(vm.state.value.selectionMode)
    }
}
