package com.razmera.locator

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.razmera.locator.data.PersonName
import com.razmera.locator.ui.ContainerScreen
import com.razmera.locator.ui.ContainersScreen
import com.razmera.locator.ui.CustomerSheetContent
import com.razmera.locator.ui.LocatorTheme
import com.razmera.locator.ui.LocalPalette
import com.razmera.locator.ui.LogScreen
import com.razmera.locator.ui.SearchScreen
import com.razmera.locator.ui.SyncScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import androidx.compose.foundation.layout.Column
import org.junit.Test

/** Renders the real screens off-device so layout and RTL can be checked by eye. */
@Composable
private fun PersonRowFixture(person: PersonName) {
    com.razmera.locator.ui.PersonRow(
        person = person,
        query = "",
        staleDays = 7,
        label = "",
        onClick = {},
        onToggle = {}
    )
}

class ScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, showSystemUi = false)

    private val repo = FakeRepo()
    private val outDir = java.io.File("/downloads/shots").apply { mkdirs() }
    private val images = java.io.File("/workspace/app-native/app/build/reports/paparazzi/release/images")

    /** Snapshot + copy it out with a readable file name. */
    private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        paparazzi.snapshot(name = name, composable = content)
        val newest = images.listFiles()?.filter { it.extension == "png" }?.maxByOrNull { it.lastModified() }
        if (newest != null) newest.copyTo(java.io.File(outDir, "$name.png"), overwrite = true)
    }
    private val scope = CoroutineScope(Dispatchers.Main)
    private val noop: () -> Unit = {}
    private val noopPerson: (PersonName) -> Unit = {}

    @Composable
    private fun Frame(
        tab: com.razmera.locator.ui.Tab = com.razmera.locator.ui.Tab.Search,
        showBar: Boolean = true,
        dark: Boolean = false,
        content: @Composable () -> Unit
    ) {
        LocatorTheme(dark = dark) {
            com.razmera.locator.ui.LocatorShell(
                current = tab,
                onSelect = {},
                onAdd = {},
                showBar = showBar
            ) { content() }
        }
    }

    @Test
    fun searchdiacritics() {
        val typed = "نُورَى"
        shot("searchdiacritics") {
            Frame(tab = com.razmera.locator.ui.Tab.Search) {
                SearchScreen(
                    repo = repo,
                    query = typed,
                    onQuery = {},
                    results = sampleNames().filter {
                        com.razmera.locator.data.Arabic.matches(it, com.razmera.locator.data.Arabic.fold(typed))
                    },
                    total = 109,
                    containerCount = 13,
                    staleDays = 7,
                    labels = mapOf(7 to "الشحن والمرتجعات"),
                    onOpen = {},
                    onGoSync = {},
                    onToggleDone = {},
                    dark = false,
                    onToggleTheme = {}
                )
            }
        }
    }

    @Test
    fun search() {
        shot("search") {
            Frame(tab = com.razmera.locator.ui.Tab.Search) {
                SearchScreen(
                    repo = repo,
                    query = "حبيبة",
                    onQuery = {},
                    results = repo.let { listOf(it) }.let { _ -> sampleNames().filter { n -> n.name.contains("حبيبة") } },
                    total = 109,
                    containerCount = 13,
                    staleDays = 7,
                    labels = mapOf(7 to "الشحن والمرتجعات"),
                    onOpen = {},
                    onGoSync = {},
                    onToggleDone = {},
                    dark = false,
                    onToggleTheme = {}
                )
            }
        }
    }

    @Test
    fun home() {
        shot("home") {
            LocatorTheme(dark = false) {
                com.razmera.locator.ui.LocatorApp(repo = repo, dark = false, onToggleTheme = {})
            }
        }
    }

    @Test
    fun racks() {
        shot("racks") {
            Frame(tab = com.razmera.locator.ui.Tab.Containers) {
                ContainersScreen(
                    count = 13,
                    repo = repo,
                    total = 109,
                    onOpen = {},
                    onAddRack = {},
                    onOpenLog = {},
                    labels = mapOf(7 to "الشحن والمرتجعات")
                )
            }
        }
    }

    @Test
    fun rackNormal() {
        shot("rack") {
            Frame(tab = com.razmera.locator.ui.Tab.Containers) {
                ContainerScreen(
                    repo = repo,
                    number = 2,
                    rackCount = 13,
                    staleDays = 7,
                    label = "",
                    isShipping = false,
                    onBack = {},
                    onMakeShipping = {},
                    onToggleDone = noopPerson,
                    onEdit = noopPerson
                )
            }
        }
    }

    @Test
    fun rackShipping() {
        shot("shipping") {
            Frame(tab = com.razmera.locator.ui.Tab.Containers) {
                ContainerScreen(
                    repo = repo,
                    number = 7,
                    rackCount = 13,
                    staleDays = 7,
                    label = "الشحن والمرتجعات",
                    isShipping = true,
                    onBack = {},
                    onMakeShipping = {},
                    onToggleDone = noopPerson,
                    onEdit = noopPerson
                )
            }
        }
    }

    @Test
    fun sync() {
        shot("sync") {
            Frame(tab = com.razmera.locator.ui.Tab.Sync) {
                SyncScreen(repo = repo, scope = scope, context = paparazzi.context)
            }
        }
    }

    @Test
    fun log() {
        shot("log") {
            Frame(tab = com.razmera.locator.ui.Tab.Log) { LogScreen(repo = repo, scope = scope) }
        }
    }

    @Test
    fun customer() {
        shot("customer") {
            Frame(tab = com.razmera.locator.ui.Tab.Search, showBar = false) {
                CustomerSheetContent(
                    repo = repo,
                    person = sampleNames().first(),
                    rackCount = 13,
                    onClose = noop,
                    preview = true
                )
            }
        }
    }

    @Test
    fun addsheet() {
        shot("addsheet") {
            Frame(tab = com.razmera.locator.ui.Tab.Containers, showBar = false) {
                com.razmera.locator.ui.AddSheet(repo = repo, count = 13, onClose = {}, preview = true)
            }
        }
    }

    @Test
    fun swipe() {
        shot("swipe") {
            Frame(tab = com.razmera.locator.ui.Tab.Containers) {
                com.razmera.locator.ui.CardBox {
                    com.razmera.locator.ui.SwipeRowPreview(offsetDp = 92f, label = "done") {
                        PersonRowFixture(sampleNames()[0])
                    }
                    com.razmera.locator.ui.ThinDivider()
                    com.razmera.locator.ui.SwipeRowPreview(offsetDp = -92f, label = "undone") {
                        PersonRowFixture(sampleNames()[1])
                    }
                    com.razmera.locator.ui.ThinDivider()
                    com.razmera.locator.ui.SwipeRowPreview(offsetDp = 0f) {
                        PersonRowFixture(sampleNames()[2])
                    }
                }
            }
        }
    }
}
