package com.razmera.locator

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.razmera.locator.data.PersonName
import com.razmera.locator.ui.ContainerScreen
import com.razmera.locator.ui.ContainersScreen
import com.razmera.locator.ui.CustomerSheet
import com.razmera.locator.ui.LocatorTheme
import com.razmera.locator.ui.LocalPalette
import com.razmera.locator.ui.LogScreen
import com.razmera.locator.ui.SearchScreen
import com.razmera.locator.ui.SyncScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test

/** Renders the real screens off-device so layout and RTL can be checked by eye. */
class ScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, showSystemUi = false)

    private val repo = FakeRepo()
    private val scope = CoroutineScope(Dispatchers.Main)
    private val noop: () -> Unit = {}
    private val noopPerson: (PersonName) -> Unit = {}

    @Composable
    private fun Frame(dark: Boolean = false, content: @Composable () -> Unit) {
        LocatorTheme(dark = dark) {
            Box(Modifier.fillMaxSize().background(LocalPalette.current.bg)) { content() }
        }
    }

    @Test
    fun search() {
        paparazzi.snapshot(name = "01-search") {
            Frame {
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
    fun racks() {
        paparazzi.snapshot(name = "02-racks") {
            Frame {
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
        paparazzi.snapshot(name = "03-rack") {
            Frame {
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
        paparazzi.snapshot(name = "04-shipping") {
            Frame {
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
        paparazzi.snapshot(name = "05-sync") {
            Frame {
                SyncScreen(repo = repo, scope = scope, context = paparazzi.context)
            }
        }
    }

    @Test
    fun log() {
        paparazzi.snapshot(name = "06-log") {
            Frame { LogScreen(repo = repo, scope = scope) }
        }
    }

    @Test
    fun customer() {
        paparazzi.snapshot(name = "07-customer") {
            Frame {
                CustomerSheet(
                    repo = repo,
                    person = sampleNames().first(),
                    rackCount = 13,
                    onClose = noop
                )
            }
        }
    }
}
