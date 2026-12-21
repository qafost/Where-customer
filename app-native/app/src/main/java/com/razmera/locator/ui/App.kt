package com.razmera.locator.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import com.razmera.locator.R
import com.razmera.locator.data.LogEntry
import com.razmera.locator.data.Arabic
import com.razmera.locator.data.PersonName
import com.razmera.locator.data.LocatorRepo
import com.razmera.locator.data.Repo
import com.razmera.locator.data.Settings
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class Tab(val label: String, val icon: Int) {
    Search("بحث", R.drawable.ic_search),
    Containers("الراكات", R.drawable.ic_box),
    Log("السجل", R.drawable.ic_clock),
    Sync("المزامنة", R.drawable.ic_refresh),
    Import("إضافة", R.drawable.ic_plus)
}

private fun timeText(at: Long): String =
    if (at <= 0L) "—" else SimpleDateFormat("d MMM · h:mm a", Locale("ar")).format(Date(at))

@Composable
internal fun LocatorShell(
    current: Tab,
    onSelect: (Tab) -> Unit,
    onAdd: () -> Unit,
    showBar: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().background(palette.bg)) {
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        if (showBar) FloatingTabBar(current = current, onSelect = onSelect, onAdd = onAdd)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocatorApp(
    repo: LocatorRepo,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    sharedText: String? = null,
    onSharedHandled: () -> Unit = {},
    autoFocusSearch: Boolean = false,
    onFocusHandled: () -> Unit = {},
    openPersonId: String? = null,
    onPersonHandled: () -> Unit = {}
) {
    var tab by remember { mutableStateOf(Tab.Search) }
    var query by remember { mutableStateOf("") }
    var openContainer by remember { mutableStateOf<Int?>(null) }
    var openReceived by remember { mutableStateOf(false) }
    var showCodes by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var addRack by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<PersonName?>(null) }
    var update by remember { mutableStateOf<com.razmera.locator.data.UpdateInfo?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        repo.ensureSettings()
        repo.restoreFromBackupIfEmpty()
        repo.autoBackupIfStale()
        // Offline-first: a failed check says nothing at all.
        com.razmera.locator.data.Updater.clearOldDownloads(context)
        update = com.razmera.locator.data.Updater.check(context)
    }

    var sharedMatches by remember { mutableStateOf<List<PersonName>?>(null) }
    var focusSearch by remember { mutableStateOf(false) }

    // A message shared from WhatsApp: match the names that really exist, never parse the text.
    LaunchedEffect(sharedText) {
        val text = sharedText?.trim().orEmpty()
        if (text.isEmpty()) return@LaunchedEffect
        val foldedText = com.razmera.locator.data.Arabic.fold(text)
        val hits = repo.allNames().filter { person ->
            val foldedName = com.razmera.locator.data.Arabic.fold(person.name)
            foldedName.length >= 3 && foldedText.contains(foldedName)
        }.distinctBy { it.id }
        when {
            hits.size == 1 -> {
                tab = Tab.Containers
                openContainer = hits.first().container
            }
            hits.size > 1 -> sharedMatches = hits
            else -> {
                tab = Tab.Search
                query = text.lineSequence().firstOrNull()?.trim()?.take(60).orEmpty()
                focusSearch = true
            }
        }
        onSharedHandled()
    }

    // The floating bubble can ask for one customer directly.
    LaunchedEffect(openPersonId) {
        val id = openPersonId ?: return@LaunchedEffect
        val person = repo.allNames().firstOrNull { it.id == id }
        if (person != null) {
            tab = Tab.Containers
            openContainer = person.container
            editing = person
        }
        onPersonHandled()
    }

    LaunchedEffect(autoFocusSearch) {
        if (autoFocusSearch) {
            tab = Tab.Search
            focusSearch = true
        }
    }

    // Re-subscribing on every recomposition rebuilt the whole query; one flow per query now.
    val resultsFlow = remember(query) { repo.search(query) }
    val results by resultsFlow.collectAsState(initial = emptyList())
    val total by repo.count().collectAsState(initial = 0)
    val allNames by repo.allNamesFlow().collectAsState(initial = emptyList())
    // فهرس الأسماء للتكرار بين الراكات: مطبَّع للبحث، و«قريب» للياء الأخيرة.
    val byFold = remember(allNames) {
        allNames.filter { !it.received && it.container > 0 }
            .groupBy { com.razmera.locator.data.Arabic.foldCached(it.name) }
    }
    val byLoose = remember(allNames) {
        allNames.filter { !it.received && it.container > 0 }
            .groupBy { com.razmera.locator.data.Arabic.looseCached(it.name) }
    }
    val settings by repo.settings().collectAsState(initial = null)
    val receivedCount by repo.receivedCount().collectAsState(initial = 0)
    val containerCount = settings?.containerCount ?: 13
    val rackLabels = repo.labels(settings)
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val keyboardOpen = WindowInsets.ime.getBottom(density) > 0

    LocatorShell(
        current = if (openContainer != null || openReceived) Tab.Containers else tab,
        onSelect = { chosen -> tab = chosen; openContainer = null; openReceived = false },
        // One add button only: inside a rack it adds to that rack, elsewhere it asks.
        onAdd = { addRack = openContainer; showAdd = true },
        showBar = !keyboardOpen
    ) {
        LaunchedEffect(tab) {
            if (tab != Tab.Search && query.isNotEmpty()) query = ""
        }
        Box(Modifier.fillMaxSize()) {
            androidx.compose.animation.Crossfade(
                targetState = tab,
                animationSpec = androidx.compose.animation.core.tween(150),
                label = "tab"
            ) { current ->
                when (current) {
                    Tab.Search -> SearchScreen(
                        repo = repo,
                        staleDays = settings?.staleDays ?: 0,
                        labels = rackLabels,
                        query = query,
                        onQuery = { query = it },
                        results = results,
                        total = total,
                        containerCount = containerCount,
                        onOpen = { openContainer = it; openReceived = false },
                        onGoSync = { tab = Tab.Sync },
                        onToggleDone = { person -> scope.launch { repo.setDone(person, !person.done) } },
                        onReceive = { person -> scope.launch { repo.receive(person) } },
                        byFold = byFold,
                        byLoose = byLoose,
                        dark = dark,
                        onToggleTheme = onToggleTheme,
                        autoFocus = focusSearch,
                        onFocused = {
                            focusSearch = false
                            onFocusHandled()
                        }
                    )
                    Tab.Containers -> ContainersScreen(
                        count = containerCount,
                        repo = repo,
                        total = total,
                        labels = rackLabels,
                        onOpen = { openContainer = it; openReceived = false },
                        onAddRack = { scope.launch { repo.addRack(containerCount + 1) } },
                        onOpenLog = { tab = Tab.Log },
                        shippingRack = settings?.shippingRack ?: 0,
                        onToggleShipping = { rack -> scope.launch { repo.toggleShipping(rack) } },
                        receivedCount = receivedCount,
                        onOpenReceived = { openReceived = true }
                    )
                    Tab.Log -> LogScreen(repo, scope)
                    Tab.Sync -> SyncScreen(repo, scope, context, onOpenCodes = { showCodes = true }, onUpdateAvailable = { update = it })
                    Tab.Import -> ImportScreen(repo, scope, containerCount)
                }
            }
            if (showCodes) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = palette.bg
                ) {
                    CodesScreen(
                        repo = repo,
                        currentCode = settings?.storeCode.orEmpty(),
                        onBack = { showCodes = false }
                    )
                }
            }
            val rack = openContainer
            if (openReceived) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = palette.bg
                ) {
                    ReceivedScreen(
                        repo = repo,
                        staleDays = settings?.staleDays ?: 7,
                        labels = rackLabels,
                        onBack = { openReceived = false },
                        onEdit = { editing = it }
                    )
                }
            }
            if (rack != null) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = palette.bg
                ) {
                ContainerScreen(
                    repo = repo,
                    number = rack,
                    rackCount = containerCount,
                    staleDays = settings?.staleDays ?: 7,
                    label = rackLabels[rack] ?: "",
                    isShipping = rack == (settings?.shippingRack ?: 0),
                    onMakeShipping = {
                        scope.launch {
                            repo.setShippingRack(rack)
                            repo.setLabel(rack, Repo.SHIPPING_LABEL)
                        }
                    },
                    onBack = { openContainer = null },
                    onToggleDone = { person -> scope.launch { repo.setDone(person, !person.done) } },
                    onEdit = { editing = it }
                )
                }
            }
        }
    }

    if (showAdd) {
        AddSheet(repo, containerCount, onClose = { showAdd = false }, fixedRack = addRack)
    }
    sharedMatches?.let { hits ->
        SharedSheet(
            hits = hits,
            onPick = { person ->
                sharedMatches = null
                tab = Tab.Containers
                openContainer = person.container
            },
            onClose = { sharedMatches = null }
        )
    }
    update?.let { found ->
        UpdateDialog(found, onDismiss = { update = null })
    }
    editing?.let { person ->
        CustomerSheet(
            repo = repo,
            person = person,
            rackCount = containerCount,
            duplicates = allNames.filter {
                it.id != person.id && it.container > 0 && !it.received &&
                    com.razmera.locator.data.Arabic.foldCached(it.name) ==
                    com.razmera.locator.data.Arabic.foldCached(person.name)
            },
            onClose = { editing = null }
        )
    }
}

/** Shown when a shared message names more than one customer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedSheet(hits: List<PersonName>, onPick: (PersonName) -> Unit, onClose: () -> Unit) {
    val palette = LocalPalette.current
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.bg
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            Text(
                "الرسالة فيها ${Arabic.names(hits.size)} — اختار مين",
                style = MaterialTheme.typography.titleLarge,
                color = palette.ink
            )
            hits.take(12).forEach { person ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.card)
                        .clickable { onPick(person) }
                        .padding(Space.m),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        person.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.ink,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (person.container > 0) "راك ${person.container}" else "شحن",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.ink2
                    )
                }
            }
            Spacer(Modifier.height(Space.l))
        }
    }
}

/** A read-only snapshot of the day; saving it never deletes or changes a single name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloseSheet(
    repo: LocatorRepo,
    scope: kotlinx.coroutines.CoroutineScope,
    onClose: () -> Unit
) {
    val palette = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var today by remember { mutableStateOf<com.razmera.locator.data.Close?>(null) }
    var previous by remember { mutableStateOf<com.razmera.locator.data.Close?>(null) }
    val history by repo.closes().collectAsState(initial = emptyList())

    LaunchedEffect(Unit) {
        val now = repo.todayClose()
        today = now
        previous = now?.let { repo.closeOf(it.day) }
    }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.bg
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            Text("تقفيل اليوم", style = MaterialTheme.typography.titleLarge, color = palette.ink)
            val snapshot = today
            if (snapshot == null) {
                Text("بيحسب…", style = MaterialTheme.typography.bodySmall, color = palette.ink2)
            } else {
                listOf(
                    "اتضاف النهارده" to "${snapshot.added}",
                    "اتسلموا النهارده" to "${snapshot.delivered}",
                    "لسه مستنية" to "${snapshot.waiting}",
                    "أكتر راك ازدحامًا" to if (snapshot.busiestCount > 0) "راك ${snapshot.busiestRack} — ${snapshot.busiestCount} اسم" else "—",
                    "إجمالي الأسماء" to "${snapshot.total}"
                ).forEach { (label, value) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.card)
                            .padding(horizontal = Space.m, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.ink2, modifier = Modifier.weight(1f))
                        Text(value, style = MaterialTheme.typography.titleMedium, color = palette.ink)
                    }
                }
                previous?.let { old ->
                    val time = java.text.SimpleDateFormat("h:mm a", java.util.Locale("ar"))
                        .format(java.util.Date(old.at))
                    Text(
                        "اليوم ده اتقفل الساعة $time — تحديث؟",
                        style = MaterialTheme.typography.bodySmall,
                        color = NotDoneRed
                    )
                }
                Spacer(Modifier.height(Space.s))
                PrimaryButton(if (previous == null) "احفظ تقفيل اليوم" else "حدّث التقفيل") {
                    scope.launch {
                        repo.saveClose(snapshot)
                        previous = repo.closeOf(snapshot.day)
                        android.widget.Toast.makeText(context, "اتحفظ", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            var closeOpen by remember { mutableStateOf(false) }
            var closeBusy by remember { mutableStateOf(false) }
            var closeResult by remember { mutableStateOf<com.razmera.locator.data.CloseResult?>(null) }
            val receivedNow by repo.receivedCount().collectAsState(initial = 0)
            Spacer(Modifier.height(Space.m))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.card)
                    .padding(horizontal = Space.m, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("مسح المستلمين", style = MaterialTheme.typography.bodyMedium, color = palette.ink)
                    Text(
                        "بيمسحهم من التليفون ومن السحابة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.ink2
                    )
                }
                Text(
                    Arabic.names(receivedNow),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.ink
                )
            }
            GhostButton(
                "امسح المستلمين وقفل اليوم",
                enabled = receivedNow > 0 && !closeBusy
            ) { closeOpen = true }
            if (closeBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            closeResult?.let { r ->
                Text(
                    buildString {
                        append("اتمسح ${Arabic.names(r.deleted)} من التليفون.")
                        if (r.verified) append(" السحابة بقت ${r.serverTotal} اسم — متأكد.")
                        else if (r.note.isNotEmpty()) append(" " + r.note)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (r.verified) DoneGreen else NotDoneRed
                )
            }
            if (closeOpen) {
                CloseReceivedDialog(
                    count = receivedNow,
                    onConfirm = {
                        closeOpen = false
                        closeBusy = true
                        scope.launch {
                            val result = repo.closeReceived()
                            closeResult = result.getOrNull()
                            if (result.isFailure) {
                                closeResult = com.razmera.locator.data.CloseResult(
                                    0, -1, false,
                                    "فشل: " + (result.exceptionOrNull()?.message ?: "")
                                )
                            }
                            closeBusy = false
                        }
                    },
                    onDismiss = { closeOpen = false }
                )
            }
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(Space.m))
                Text("التقفيلات السابقة", style = MaterialTheme.typography.titleMedium, color = palette.ink)
                history.take(10).forEach { close ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.card)
                            .padding(horizontal = Space.m, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(close.day, style = MaterialTheme.typography.labelMedium, color = palette.ink, modifier = Modifier.weight(1f))
                        Text(
                            "${close.delivered} اتسلموا · ${close.total} إجمالي",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.ink2
                        )
                    }
                }
            }
            Spacer(Modifier.height(Space.l))
        }
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = palette.ink,
            maxLines = 1
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.ink2,
            maxLines = 2
        )
    }
}

@Composable
internal fun FloatingTabBar(current: Tab, onSelect: (Tab) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val tabs = listOf(Tab.Search, Tab.Containers, Tab.Log, Tab.Sync)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Space.m, vertical = Space.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Coloured round add button, outside the bar (lands on the right in RTL).
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(BrandPink)
                .clickable { onAdd() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(R.drawable.ic_plus),
                contentDescription = "أضف أسماء",
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }

        // Flat white bar, no shadow. The active item grows into a pill with its label.
        Row(
            Modifier
                .weight(1f)
                .height(64.dp)
                .clip(CircleShape)
                .background(palette.card)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            tabs.forEach { item ->
                val active = item == current
                Row(
                    Modifier
                        .animateContentSize()
                        .clip(CircleShape)
                        .then(if (active) Modifier.background(palette.searchBg) else Modifier)
                        .clickable { onSelect(item) }
                        .padding(horizontal = if (active) 14.dp else 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painterResource(item.icon),
                        contentDescription = item.label,
                        tint = if (active) BrandPink else palette.ink2,
                        modifier = Modifier.size(24.dp)
                    )
                    if (active) {
                        Text(
                            item.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.ink,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- search

@Composable
internal fun SearchScreen(
    repo: LocatorRepo,
    query: String,
    onQuery: (String) -> Unit,
    results: List<PersonName>,
    total: Int,
    containerCount: Int,
    staleDays: Int,
    labels: Map<Int, String>,
    onOpen: (Int) -> Unit,
    onGoSync: () -> Unit,
    onToggleDone: (PersonName) -> Unit,
    onReceive: (PersonName) -> Unit = {},
    byFold: Map<String, List<PersonName>> = emptyMap(),
    byLoose: Map<String, List<PersonName>> = emptyMap(),
    dark: Boolean,
    onToggleTheme: () -> Unit,
    autoFocus: Boolean = false,
    onFocused: () -> Unit = {}
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            searchFocus.requestFocus()
            keyboard?.show()
            onFocused()
        }
    }
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var sort by remember { mutableStateOf(prefs.getString("sort", "az") ?: "az") }
    var recent by remember { mutableStateOf(prefs.getString("recent", "") ?: "") }
    val recentList = remember(recent) { recent.split("|").filter { it.isNotBlank() }.take(5) }
    var stale by remember { mutableStateOf(0) }
    // آخر واحدة استلمت، عشان «رجّع» ترجّعها لمكانها بالظبط.
    var receiveUndo by remember { mutableStateOf<PersonName?>(null) }
    LaunchedEffect(receiveUndo) {
        if (receiveUndo != null) {
            kotlinx.coroutines.delay(5000)
            receiveUndo = null
        }
    }

    LaunchedEffect(staleDays, total) {
        stale = if (staleDays > 0) repo.countStale(staleDays) else 0
    }

    fun rememberQuery(q: String) {
        val clean = q.trim()
        if (clean.isEmpty()) return
        val next = (listOf(clean) + recentList).distinct().take(5)
        recent = next.joinToString("|")
        prefs.edit().putString("recent", recent).apply()
    }

    val sorted = remember(results, sort) {
        when (sort) {
            "new" -> results.sortedByDescending { it.addedAt }
            "old" -> results.sortedBy { it.addedAt }
            else -> results.sortedBy { it.name }
        }
    }
    val suggestions = remember(results, query) {
        if (query.isBlank()) emptyList()
        else results.filter { it.name.startsWith(query.trim(), ignoreCase = true) }
            .distinctBy { it.name }
            .take(6)
    }

    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "أين الزبونة؟",
            subtitle = "${Arabic.names(total)} · $containerCount راك",
            trailing = {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.card)
                        .clickable { onToggleTheme() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painterResource(if (dark) R.drawable.ic_sun else R.drawable.ic_moon),
                        contentDescription = "الوضع الليلي",
                        tint = palette.ink2,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        )
        SearchField(
            query = query,
            onQuery = onQuery,
            onVoice = onQuery,
            focusRequester = searchFocus
        )

        if (query.isBlank()) {
            if (recentList.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Space.m, vertical = Space.s),
                    horizontalArrangement = Arrangement.spacedBy(Space.s)
                ) {
                    items(recentList) { term ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(palette.card)
                                .clickable { onQuery(term) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) { Text(term, style = MaterialTheme.typography.labelMedium, color = palette.ink2) }
                    }
                }
            }
            if (stale > 0) {
                Box(Modifier.padding(horizontal = Space.m, vertical = Space.s)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFFFFF4E5))
                            .padding(horizontal = Space.m, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s)
                    ) {
                        Text(
                            "${Arabic.names(stale)} بقالهم أكتر من $staleDays يوم — راجعهم.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF92400E)
                        )
                    }
                }
            }
            Spacer(Modifier.height(Space.l))
            if (total == 0) {
                EmptyNote("لسه مفيش أسماء على التليفون", "اربط التطبيق بكود المتجر وتلاقي كل الأسماء هنا.")
                Spacer(Modifier.height(Space.m))
                Box(Modifier.padding(horizontal = Space.m)) {
                    PrimaryButton("اربط بكود المتجر", onClick = onGoSync)
                }
            } else {
                EmptyNote("دوّر على زبونة", "اكتب اسم، أو رقم الراك، أو كلمة من الملاحظة.")
            }
        } else {
            if (suggestions.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.xs),
                    verticalArrangement = Arrangement.spacedBy(Space.s)
                ) {
                    suggestions.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            row.forEach { person ->
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.card)
                                        .clickable { rememberQuery(person.name); onQuery(person.name) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        person.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s)
            ) {
                Text(
                    "${sorted.size} نتيجة",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.ink2,
                    modifier = Modifier.weight(1f)
                )
                listOf("az" to "أبجدي", "new" to "الأحدث", "old" to "الأقدم").forEach { (key, label) ->
                    val active = sort == key
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (active) palette.ink else palette.card)
                            .clickable {
                                sort = key
                                prefs.edit().putString("sort", key).apply()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) palette.bg else palette.ink2
                        )
                    }
                }
            }
            Box(Modifier.fillMaxSize()) {
                if (sorted.isEmpty()) {
                    EmptyNote("مفيش حد بالبحث ده", "جرّب اسم تاني، أو رقم الراك، أو كلمة من الملاحظة.")
                } else {
                    CardBox {
                        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                            items(sorted, key = { it.id }) { person ->
                                SwipeRow(
                                    onSwipeRight = {
                                        receiveUndo = person
                                        onReceive(person)
                                    },
                                    onSwipeLeft = { scope.launch { repo.setDone(person, false) } }
                                ) {
                                    PersonRow(
                                        person = person,
                                        query = query,
                                        staleDays = staleDays,
                                        label = labels[person.container] ?: "",
                                        duplicateRacks = duplicateRacks(person, byFold),
                                        nearRacks = nearRacks(person, byFold, byLoose),
                                        onClick = { rememberQuery(query); onOpen(person.container) },
                                        onToggle = {
                                            if (person.done) onToggleDone(person)
                                            else {
                                                receiveUndo = person
                                                onReceive(person)
                                            }
                                        }
                                    )
                                }
                                if (person != sorted.last()) ThinDivider()
                            }
                        }
                    }
                }
                receiveUndo?.let { person ->
                    Row(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = Space.m, vertical = Space.s)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.ink)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "استلمت — ${person.name} · اتنقلت لراك المستلمين",
                            color = palette.bg,
                            fontSize = 13.sp,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "رجّع",
                            color = palette.bg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable {
                                    scope.launch { repo.restorePeople(listOf(person)) }
                                    receiveUndo = null
                                }
                                .padding(start = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PersonRow(
    person: PersonName,
    query: String,
    staleDays: Int,
    label: String = "",
    onClick: () -> Unit,
    onToggle: (() -> Unit)? = null,
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    duplicateRacks: List<Int> = emptyList(),
    nearRacks: List<Int> = emptyList()
) {
    val palette = LocalPalette.current
    val colour = rackColor(person.container)
    val known = person.addedAt > 0L
    val days = if (known) ((System.currentTimeMillis() - person.addedAt) / 86_400_000L).toInt() else 0
    val stale = known && staleDays > 0 && days > staleDays && !person.done
    val context = androidx.compose.ui.platform.LocalContext.current
    val subtitle = buildString {
        append(
            when {
                person.received && person.container > 0 -> "من راك ${person.container}"
                person.container > 0 -> "راك ${person.container}"
                else -> "شحن ومرتجعات"
            }
        )
        // لو فيه تكرار، السطر بيقوله على طول بدل التفاصيل — عشان ما يتقصّش.
        if (duplicateRacks.isNotEmpty()) {
            append(" · موجود كمان في " + duplicateRacks.joinToString(" و") { "راك $it" })
        } else {
            if (label.isNotEmpty()) append(" · $label")
            if (person.area.isNotEmpty()) append(" · ${person.area}")
            append(if (known) " · بقاله $days يوم" else " · تاريخ غير معروف")
            if (nearRacks.isNotEmpty()) {
                append(" · قريب من اسم في " + nearRacks.joinToString(" و") { "راك $it" })
            }
        }
    }
    RowItem(
        leading = {
            if (selected != null) {
                Box(
                    Modifier
                        .size(Size.avatar)
                        .background(if (selected) BrandPink else palette.searchBg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) Icon(
                        painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    ) else Text(person.name.take(1), style = MaterialTheme.typography.titleMedium, color = colour)
                }
            } else {
                PersonAvatar(id = person.id, name = person.name, size = Size.avatar)
            }
        },
        title = person.name,
        subtitle = subtitle,
        subtitleColor = if (stale || duplicateRacks.isNotEmpty()) NotDoneRed else null,
        onLongClick = onLongClick,
        trailing = {
            if (selected == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.xs)
                ) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable { copyRackLine(context, person) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_copy),
                            contentDescription = "انسخ الاسم والراك",
                            tint = palette.ink2,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    StatusBadge(person.done, onToggle)
                }
            }
        },
        onClick = onClick
    )
}

/** «الاسم — راك ٧» exactly as the app shows it, ready to paste in WhatsApp. */
internal fun copyRackLine(context: android.content.Context, person: PersonName) {
    val line = com.razmera.locator.data.PersonLabel.line(person)
    val manager = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
        as android.content.ClipboardManager
    manager.setPrimaryClip(android.content.ClipData.newPlainText("زبونة", line))
    android.widget.Toast.makeText(context, "اتنسخ", android.widget.Toast.LENGTH_SHORT).show()
}

@Composable
private fun paletteOf() = LocalPalette.current

/**
 * نفس الاسم في أكتر من راك: بنقارن بالشكل المطبَّع بتاع البحث (تشكيل، همزات، تاء مربوطة،
 * «ال» في الأول، مسافات) — فـ«أحمد» و«احمد» اسم واحد. والقريب: نفس الحروف بعد ما نعتبر
 * الياء الأخيرة ألف («نورى» = «نوري» = «نورا»)، وده بيتعرض كـ«قريب» ومش بيتدمج لوحده أبدًا.
 */
private fun duplicateRacks(person: PersonName, byFold: Map<String, List<PersonName>>): List<Int> =
    (byFold[com.razmera.locator.data.Arabic.foldCached(person.name)] ?: emptyList())
        .filter { it.container != person.container && it.container > 0 }
        .map { it.container }
        .distinct()
        .sorted()

private fun nearRacks(
    person: PersonName,
    byFold: Map<String, List<PersonName>>,
    byLoose: Map<String, List<PersonName>>
): List<Int> {
    val same = com.razmera.locator.data.Arabic.foldCached(person.name)
    return (byLoose[com.razmera.locator.data.Arabic.looseCached(person.name)] ?: emptyList())
        .filter {
            it.container != person.container && it.container > 0 &&
                com.razmera.locator.data.Arabic.foldCached(it.name) != same
        }
        .map { it.container }
        .distinct()
        .sorted()
}

/**
 * A row you can drag: right = استلم (أخضر), left = ما استلم (أحمر). اللون بيملا الصف
 * وانت بتسحب، ومفيش حاجة بتحصل تحت الحد. السحب قصير عن قصد: ٦٤dp بتكفي.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SwipeRow(
    onSwipeRight: () -> Unit,
    onSwipeLeft: () -> Unit,
    rightLabel: String = "استلم",
    leftLabel: String = "ما استلم",
    previewOffset: Float? = null,
    previewLabel: String? = null,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val offset = remember { androidx.compose.runtime.mutableFloatStateOf(previewOffset ?: 0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val limit = with(density) { 120.dp.toPx() }
    val trigger = with(density) { 64.dp.toPx() }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val armed = remember { intArrayOf(0) }
    val palette = LocalPalette.current
    val dragState = androidx.compose.foundation.gestures.rememberDraggableState { delta ->
        // Synchronous: the row follows the finger inside the same frame, no coroutine per event.
        offset.floatValue = (offset.floatValue + delta).coerceIn(-limit, limit)
        val now = when {
            offset.floatValue > trigger -> 1
            offset.floatValue < -trigger -> -1
            else -> 0
        }
        if (now != armed[0]) {
            armed[0] = now
            if (now != 0) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        }
    }
    // Everything that depends on the drag is read inside graphicsLayer (draw phase), so a drag
    // never recomposes or re-lays-out the row or the list behind it.
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Size.cardRadius))
            .background(palette.card)
    ) {
        // اللون بيمشي مع الصبع في الـdraw بس: مفيش recompose ولا relayout.
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = (offset.floatValue / (trigger * 0.5f)).coerceIn(0f, 1f) }
                .background(DoneGreen)
        )
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = (-offset.floatValue / (trigger * 0.5f)).coerceIn(0f, 1f) }
                .background(NotDoneRed)
        )
        Row(
            Modifier
                .align(Alignment.CenterEnd)
                .graphicsLayer { alpha = (offset.floatValue / (trigger * 0.6f)).coerceIn(0f, 1f) }
                .padding(horizontal = Space.gutter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Text(rightLabel, style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
        Row(
            Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer { alpha = (-offset.floatValue / (trigger * 0.6f)).coerceIn(0f, 1f) }
                .padding(horizontal = Space.gutter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Text(leftLabel, style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
        Box(
            Modifier
                .graphicsLayer { translationX = offset.floatValue }
                .background(palette.card)
                .draggable(
                    state = dragState,
                    orientation = androidx.compose.foundation.gestures.Orientation.Horizontal,
                    onDragStopped = {
                        scope.launch {
                            val settled = when {
                                offset.floatValue > trigger -> 1
                                offset.floatValue < -trigger -> -1
                                else -> 0
                            }
                            armed[0] = 0
                            if (settled == 0) {
                                androidx.compose.animation.core.animate(
                                    initialValue = offset.floatValue,
                                    targetValue = 0f,
                                    animationSpec = androidx.compose.animation.core.tween(150)
                                ) { v, _ -> offset.floatValue = v }
                            } else {
                                androidx.compose.animation.core.animate(
                                    initialValue = offset.floatValue,
                                    targetValue = settled * limit,
                                    animationSpec = androidx.compose.animation.core.tween(120)
                                ) { v, _ -> offset.floatValue = v }
                                offset.floatValue = 0f
                                if (settled > 0) onSwipeRight() else onSwipeLeft()
                            }
                        }
                    }
                )
        ) { content() }
    }
}

@Composable
internal fun SwipeRowPreview(offsetDp: Float, label: String? = null, content: @Composable () -> Unit) {
    SwipeRow(
        onSwipeRight = {},
        onSwipeLeft = {},
        previewOffset = with(androidx.compose.ui.platform.LocalDensity.current) { offsetDp.dp.toPx() },
        previewLabel = label
    ) { content() }
}

// ---------------------------------------------------------------- containers

@Composable
internal fun ContainersScreen(
    count: Int,
    repo: LocatorRepo,
    total: Int,
    onOpen: (Int) -> Unit,
    onAddRack: () -> Unit,
    onOpenLog: () -> Unit,
    labels: Map<Int, String>,
    shippingRack: Int = 0,
    onToggleShipping: (Int) -> Unit = {},
    receivedCount: Int = 0,
    onOpenReceived: () -> Unit = {},
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val stats by repo.rackStats().collectAsState(initial = emptyList())
    val statsByRack = remember(stats) { stats.associateBy { it.container } }
    val deliveredToday by repo.doneToday().collectAsState(initial = 0)
    var adding by remember { mutableStateOf(false) }
    var rackNumber by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "الراكات",
            subtitle = "$count راك · ${Arabic.names(total)}",
            trailing = {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.card)
                        .clickable { onOpenLog() }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("السجل", style = MaterialTheme.typography.labelMedium, color = palette.ink2)
                }
                Spacer(Modifier.width(Space.s))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.ink)
                        .clickable {
                            adding = true
                            scope.launch { rackNumber = repo.firstFreeRack().toString() }
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_plus), contentDescription = null, tint = palette.bg, modifier = Modifier.size(18.dp))
                    Text("راك جديد", style = MaterialTheme.typography.labelMedium, color = palette.bg)
                }
            }
        )
        var showClose by remember { mutableStateOf(false) }
        val busiest = stats.maxByOrNull { it.total }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.m)
                .padding(bottom = Space.s),
            horizontalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            StatCell(value = "$total", label = "اسم", modifier = Modifier.weight(1f))
            StatCell(value = "$deliveredToday", label = "اتسلموا النهارده", modifier = Modifier.weight(1f))
            StatCell(
                value = if (busiest != null && busiest.total > 0) "راك ${busiest.container}" else "—",
                label = if (busiest != null && busiest.total > 0) "${busiest.total} اسم — أكتر راك" else "مفيش بيانات",
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.m)
                .padding(bottom = Space.s)
        ) {
            GhostButton("تقفيل اليوم") { showClose = true }
        }
        if (showClose) {
            CloseSheet(repo, scope, onClose = { showClose = false })
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(start = Space.m, end = Space.m, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (receivedCount > 0) {
                item(key = "received") {
                    ReceivedTile(count = receivedCount, onClick = onOpenReceived)
                }
            }
            items(count) { index ->
                val number = index + 1
                val stat = statsByRack[number]
                ContainerTile(
                    number = number,
                    size = stat?.total ?: 0,
                    doneCount = stat?.doneCount ?: 0,
                    label = labels[number] ?: "",
                    isShipping = shippingRack == number,
                    onToggleShipping = { onToggleShipping(number) },
                    onClick = { onOpen(number) }
                )
            }
        }
    }

    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("راك جديد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    Text("اكتب رقم الراك اللي عايزه.", style = MaterialTheme.typography.bodySmall, color = palette.ink2)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.searchBg)
                            .padding(horizontal = Space.m),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = rackNumber,
                            onValueChange = { value -> rackNumber = value.filter { it.isDigit() }.take(3) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                Text(
                    "أضف",
                    color = palette.tint,
                    modifier = Modifier.clickable {
                        val value = rackNumber.toIntOrNull()
                        if (value != null && value > 0) {
                            onAddRack()
                            scope.launch { repo.addRack(value) }
                            adding = false
                        }
                    }.padding(Space.s)
                )
            },
            dismissButton = {
                Text("إلغاء", modifier = Modifier.clickable { adding = false }.padding(Space.s))
            }
        )
    }
}

@Composable
private fun RackAction(
    text: String,
    icon: Int,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = if (danger) NotDoneRed else palette.ink,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (danger) NotDoneRed else palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ContainerTile(
    number: Int,
    size: Int,
    doneCount: Int,
    label: String,
    isShipping: Boolean,
    onToggleShipping: () -> Unit,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    val colour = rackColor(number)
    val empty = size == 0
    Box(Modifier.fillMaxWidth()) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (empty) palette.card.copy(alpha = 0.55f) else palette.card)
            .clickable(onClick = onClick)
            .padding(Space.s),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "$number",
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            color = if (empty) palette.ink2.copy(alpha = 0.55f) else colour
        )
        Spacer(Modifier.height(6.dp))
        if (label.isNotEmpty()) {
            Text(
                label,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFB45309),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            Spacer(Modifier.height(3.dp))
        }
        if (empty) {
            Text("فاضي", style = MaterialTheme.typography.bodySmall, color = palette.ink2.copy(alpha = 0.55f))
        } else {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(colour.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(Arabic.names(size), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colour)
                if (doneCount > 0) Text("· $doneCount ✓", fontSize = 11.sp, color = DoneGreen)
            }
        }
    }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 2.dp, end = 2.dp)
                .size(34.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleShipping),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(if (isShipping) R.drawable.ic_star_filled else R.drawable.ic_star),
                contentDescription = if (isShipping) "إلغاء تعيين راك الشحن" else "خلّيه راك الشحن",
                tint = if (isShipping) Color(0xFFF59E0B) else palette.ink2.copy(alpha = 0.45f),
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/** كارت مميز في شبكة الراكات: مش راك مرقّم، ومش بيتحسب في «لسه مستنية». */
@Composable
private fun ReceivedTile(count: Int, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(palette.card)
            .clickable(onClick = onClick)
            .padding(Space.s),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = DoneGreen,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "المستلمين",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.ink2,
            maxLines = 1
        )
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(DoneGreen.copy(alpha = 0.12f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(Arabic.names(count), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DoneGreen)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ContainerScreen(
    repo: LocatorRepo,
    number: Int,
    rackCount: Int,
    staleDays: Int,
    label: String,
    isShipping: Boolean,
    onBack: () -> Unit,
    onMakeShipping: () -> Unit,
    onToggleDone: (PersonName) -> Unit,
    onEdit: (PersonName) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val names by repo.inContainer(number).collectAsState(initial = emptyList())
    var filter by remember { mutableStateOf(0) }
    var selecting by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var moveTo by remember { mutableStateOf<Boolean>(false) }
    var editingLabel by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<PersonName?>(null) }
    // The last swipe, so a wrong one can be taken back without hunting in the log.
    var undo by remember { mutableStateOf<Triple<PersonName, Boolean, Boolean>?>(null) }
    var mergeUndo by remember { mutableStateOf<LogEntry?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var resetUndo by remember { mutableStateOf<List<PersonName>?>(null) }
    // آخر واحدة اتنقلت لراك المستلمين من هنا.
    var receiveUndo by remember { mutableStateOf<PersonName?>(null) }
    LaunchedEffect(receiveUndo) {
        if (receiveUndo != null) {
            kotlinx.coroutines.delay(5000)
            receiveUndo = null
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(undo) {
        if (undo != null) {
            kotlinx.coroutines.delay(4000)
            undo = null
        }
    }
    var labelText by remember { mutableStateOf(label) }

    val shown = when (filter) {
        1 -> names.filter { it.done }
        2 -> names.filter { !it.done }
        else -> names
    }
    val delivered = names.count { it.done }

    if (isShipping) {
        ShippingRackScreen(
            repo = repo,
            number = number,
            label = label,
            staleDays = staleDays,
            names = names,
            onBack = onBack,
            onEdit = onEdit,
            onStatus = { person, status -> scope.launch { repo.setStatus(person, status) } }
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "راك $number",
            subtitle = if (label.isEmpty()) "${Arabic.names(names.size)} · $delivered استلم"
            else "$label · ${Arabic.names(names.size)} · $delivered استلم",
            leading = {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.card)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painterResource(R.drawable.ic_chevron),
                        contentDescription = "رجوع",
                        tint = palette.ink,
                        modifier = Modifier.size(18.dp).rotate(180f)
                    )
                }
            }
        )

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.m),
            horizontalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            RackAction("اسم الراك", R.drawable.ic_box, Modifier.weight(1f)) { labelText = label; editingLabel = true }
            RackAction(if (selecting) "إلغاء" else "تحديد", R.drawable.ic_select, Modifier.weight(1f)) {
                selecting = !selecting
                selected.clear()
            }
            RackAction("حذف الراك", R.drawable.ic_trash, Modifier.weight(1f), danger = true) { confirmDelete = true }
            RackAction(
                "تصفير الراك",
                R.drawable.ic_refresh,
                Modifier.weight(1f),
                danger = names.isNotEmpty()
            ) { if (names.isNotEmpty()) confirmReset = true }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.m)
                .padding(top = Space.s, bottom = Space.m),
            horizontalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            listOf("الكل" to 0, "استلم" to 1, "ما استلم" to 2).forEach { (label, value) ->
                val active = filter == value
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) palette.ink else palette.card)
                        .clickable { filter = value }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) palette.bg else palette.ink2
                    )
                }
            }
        }

        if (delivered > 0 && !selecting) {
            Box(Modifier.padding(horizontal = Space.m).padding(bottom = Space.s)) {
                GhostButton("حذف كل اللي اتسلم ($delivered)") {
                    scope.launch { repo.deleteDelivered(number) }
                }
            }
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
        if (shown.isEmpty()) {
            EmptyNote(
                if (names.isEmpty()) "الراك ده فاضي" else "مفيش حد بالحالة دي",
                if (names.isEmpty()) "ضيف أسماء فيه من تبويب إضافة." else null
            )
        } else {
            CardBox {
                LazyColumn(contentPadding = PaddingValues(bottom = if (selecting) 96.dp else 24.dp)) {
                    items(shown, key = { it.id }, contentType = { "person" }) { person ->
                        val isSelected = selected.contains(person.id)
                        SwipeRow(
                            onSwipeRight = {
                                scope.launch { repo.receive(person) }
                                receiveUndo = person
                            },
                            onSwipeLeft = {
                                val was = person.done
                                scope.launch { repo.setDone(person, false) }
                                undo = Triple(person, false, was)
                            }
                        ) {
                        PersonRow(
                            person = person,
                            query = "",
                            staleDays = staleDays,
                            label = label,
                            selected = if (selecting) isSelected else null,
                            onClick = {
                                if (selecting) {
                                    if (isSelected) selected.remove(person.id) else selected.add(person.id)
                                } else onEdit(person)
                            },
                            onToggle = {
                                if (person.done) onToggleDone(person)
                                else {
                                    scope.launch { repo.receive(person) }
                                    receiveUndo = person
                                }
                            },
                            onLongClick = if (selecting) null else { { pendingDelete = person } }
                        )
                        }
                        if (person != shown.last()) ThinDivider()
                    }
                }
            }
        }
        resetUndo?.let { people ->
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = Space.m, vertical = Space.s)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.ink)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "اتمسح ${Arabic.names(people.size)} من راك $number",
                    color = palette.bg,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "رجّع",
                    color = palette.bg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable {
                            scope.launch { repo.restorePeople(people) }
                            resetUndo = null
                        }
                        .padding(2.dp)
                )
            }
        }
        mergeUndo?.let { entry ->
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = Space.m, vertical = Space.s)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.ink)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "اتدمجوا في «${entry.name}»",
                    color = palette.bg,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "رجّع",
                    color = palette.bg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable {
                            scope.launch { repo.undo(entry) }
                            mergeUndo = null
                        }
                        .padding(2.dp)
                )
            }
        }
        receiveUndo?.let { person ->
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = Space.m, vertical = Space.s)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.ink)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "استلمت — ${person.name} · اتنقلت لراك المستلمين",
                    color = palette.bg,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "رجّع",
                    color = palette.bg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable {
                            scope.launch { repo.restorePeople(listOf(person)) }
                            receiveUndo = null
                        }
                        .padding(start = 12.dp)
                )
            }
        }
        undo?.let { (person, nowDone, was) ->
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = Space.m, vertical = Space.s)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.ink)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    (if (nowDone) "اتعلّم استلم — " else "اتعلّم ما استلم — ") + person.name,
                    color = palette.bg,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "رجّع",
                    color = palette.bg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable {
                            scope.launch { repo.setDone(person, was) }
                            undo = null
                        }
                        .padding(start = 12.dp)
                )
            }
        }
        }

        if (selecting) {
            val chosen = names.filter { selected.contains(it.id) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.m, vertical = Space.s),
                horizontalArrangement = Arrangement.spacedBy(Space.s)
            ) {
                Box(Modifier.weight(1f)) {
                    PrimaryButton(
                        if (chosen.isEmpty()) "اختار أسماء" else "حذف ${chosen.size}",
                        enabled = chosen.isNotEmpty()
                    ) {
                        scope.launch {
                            repo.removeMany(chosen)
                            selected.clear()
                            selecting = false
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    GhostButton("نقل لراك", enabled = chosen.isNotEmpty()) { moveTo = true }
                }
                Box(Modifier.weight(1f)) {
                    GhostButton("دمج", enabled = chosen.size == 2) {
                        val first = chosen[0]
                        val second = chosen[1]
                        val keep = if (first.addedAt in 1 until second.addedAt || second.addedAt == 0L) first else second
                        val drop = if (keep.id == first.id) second else first
                        scope.launch {
                            val entry = repo.merge(keep, drop)
                            if (entry == null) {
                                android.widget.Toast.makeText(context, "مش قادر يدمج", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                mergeUndo = entry
                                selected.clear()
                                selecting = false
                            }
                        }
                    }
                }
            }
            if (chosen.size > 2) {
                Text(
                    "الدمج ب٢ بس — انت مختار ${chosen.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.ink2,
                    modifier = Modifier.padding(horizontal = Space.m)
                )
            }
        }
    }

    if (confirmReset) {
        val victims = names
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("تصفير راك $number؟") },
            text = {
                Text(
                    "هتمسح ${Arabic.names(victims.size)} من راك $number. تقدر ترجّعهم كلهم من الشريط اللي تحت.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Text(
                    "امسح الكل",
                    color = NotDoneRed,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable {
                            confirmReset = false
                            scope.launch {
                                repo.removeMany(victims)
                                resetUndo = victims
                                selecting = false
                                selected.clear()
                            }
                        }
                        .padding(Space.s)
                )
            },
            dismissButton = {
                Text(
                    "إلغاء",
                    color = palette.ink2,
                    modifier = Modifier.clickable { confirmReset = false }.padding(Space.s)
                )
            }
        )
    }

    pendingDelete?.let { victim ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("تحذف ${victim.name}؟") },
            text = { Text("هتتشال من راك $number. تقدر ترجّعها من السجل في أي وقت.") },
            confirmButton = {
                Text(
                    "احذف",
                    color = NotDoneRed,
                    modifier = Modifier
                        .clickable {
                            scope.launch { repo.remove(victim) }
                            pendingDelete = null
                        }
                        .padding(Space.s)
                )
            },
            dismissButton = {
                Text("إلغاء", modifier = Modifier.clickable { pendingDelete = null }.padding(Space.s))
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف راك $number؟") },
            text = { Text("هيتشال ${Arabic.names(names.size)}، والراكات اللي بعده هتترقّم من جديد. الحذف بيتزامن مع باقي الأجهزة.") },
            confirmButton = {
                Text("احذف", color = NotDoneRed, modifier = Modifier.clickable {
                    confirmDelete = false
                    scope.launch {
                        repo.deleteRack(number)
                        onBack()
                    }
                }.padding(Space.s))
            },
            dismissButton = {
                Text("إلغاء", modifier = Modifier.clickable { confirmDelete = false }.padding(Space.s))
            }
        )
    }

    if (editingLabel) {
        ModalBottomSheet(
            onDismissRequest = { editingLabel = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.bg
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.m)
            ) {
                Text("اسم راك $number", style = MaterialTheme.typography.titleLarge, color = palette.ink)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.card)
                        .padding(horizontal = Space.gutter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = labelText,
                        onValueChange = { labelText = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                        modifier = Modifier.weight(1f)
                    )
                    if (labelText.isEmpty()) {
                        Text("مثال: الشحن والمرتجعات", style = MaterialTheme.typography.bodyLarge, color = palette.ink2)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Box(Modifier.weight(1f)) {
                        PrimaryButton("حفظ") {
                            scope.launch {
                                repo.setLabel(number, labelText)
                                editingLabel = false
                            }
                        }
                    }
                    GhostButton("مسح") {
                        scope.launch {
                            repo.setLabel(number, "")
                            labelText = ""
                            editingLabel = false
                        }
                    }
                }
                Spacer(Modifier.height(Space.m))
            }
        }
    }

    if (moveTo) {
        ModalBottomSheet(
            onDismissRequest = { moveTo = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.bg
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.m)
            ) {
                Text("انقل ${Arabic.names(selected.size)} لراك", style = MaterialTheme.typography.titleLarge, color = palette.ink)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    items((1..rackCount).toList()) { n ->
                        val colour = rackColor(n)
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(colour)
                                .clickable {
                                    val chosen = names.filter { selected.contains(it.id) }
                                    scope.launch {
                                        repo.moveMany(chosen, n)
                                        selected.clear()
                                        selecting = false
                                        moveTo = false
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 11.dp)
                        ) { Text("$n", style = MaterialTheme.typography.labelLarge, color = Color.White) }
                    }
                }
                Spacer(Modifier.height(Space.m))
            }
        }
    }
}

private val shippingStates = listOf(
    "ready" to "جاهز للشحن",
    "shipped" to "اتشحن",
    "returned" to "مرتجع",
    "delivered" to "تم التسليم"
)

private fun stateColour(state: String): Color = when (state) {
    "ready" -> Color(0xFF2563EB)
    "shipped" -> Color(0xFF7C3AED)
    "returned" -> Color(0xFFDC2626)
    "delivered" -> Color(0xFF15A34A)
    else -> Color(0xFF8A8A8E)
}

/** تأكيد مسح المستلمين: العدد مكتوب، والمسح بيتمسح من التليفون ومن السحابة. */
@Composable
internal fun CloseReceivedDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مسح المستلمين؟") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("هيتمسح ${Arabic.names(count)} من التليفون.", style = MaterialTheme.typography.bodyMedium, color = palette.ink)
                Text("ونفس الحاجة من السحابة: السحابة بتتبدل بالأسماء اللي فاضلة.", style = MaterialTheme.typography.bodyMedium, color = palette.ink)
                Text("هتتحفظ نسخة محلية الأول.", style = MaterialTheme.typography.bodyMedium, color = palette.ink)
            }
        },
        confirmButton = {
            Text(
                "امسح",
                color = NotDoneRed,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onConfirm).padding(Space.s)
            )
        },
        dismissButton = {
            Text("إلغاء", color = palette.ink2, modifier = Modifier.clickable(onClick = onDismiss).padding(Space.s))
        }
    )
}

/** تأكيد استبدال: بيقول بالظبط إيه اللي هيتمسح وكام. */
@Composable
internal fun ReplaceDialog(
    title: String,
    lines: List<String>,
    confirm: String,
    danger: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lines.forEach { line ->
                    Text(
                        line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (line.startsWith("خد بالك")) NotDoneRed else palette.ink
                    )
                }
            }
        },
        confirmButton = {
            Text(
                confirm,
                color = if (danger) NotDoneRed else palette.ink,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onConfirm).padding(Space.s)
            )
        },
        dismissButton = {
            Text(
                "إلغاء",
                color = palette.ink2,
                modifier = Modifier.clickable(onClick = onDismiss).padding(Space.s)
            )
        }
    )
}

/**
 * الأكواد اللي التليفون ده استخدمها، وعدد الأسماء في كل واحد — بقراءة مباشرة لكل كود.
 * مفيش قايمة لكل الأكواد اللي على السيرفر: دي محتاجة صلاحية list، وأي حد معاه مفتاح
 * التطبيق يقدر يقراها — يعني نفس اللي بنقفله.
 */
@Composable
internal fun CodesScreen(
    repo: LocatorRepo,
    currentCode: String,
    onBack: () -> Unit,
    preview: List<com.razmera.locator.data.CodeInfo>? = null
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var codes by remember {
        mutableStateOf(prefs.getString("codes", "").orEmpty().split("|").filter { it.isNotBlank() })
    }
    var info by remember { mutableStateOf(preview ?: emptyList()) }
    var loading by remember { mutableStateOf(preview == null) }
    var typed by remember { mutableStateOf("") }

    fun remember(list: List<String>) {
        val clean = list.map { it.uppercase().filter { c -> c.isLetterOrDigit() }.take(6) }
            .filter { it.isNotBlank() }.distinct()
        codes = clean
        prefs.edit().putString("codes", clean.joinToString("|")).apply()
    }

    LaunchedEffect(currentCode, codes) {
        if (preview != null) return@LaunchedEffect
        val all = (listOf(currentCode) + codes).filter { it.isNotBlank() }.distinct()
        if (all.isEmpty()) {
            loading = false
            info = emptyList()
            return@LaunchedEffect
        }
        loading = true
        info = repo.codeInfo(all)
        loading = false
        if (all.size != codes.size) remember(all)
    }

    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "الأكواد",
            subtitle = "${Arabic.names(info.sumOf { it.names })} في ${info.size} كود",
            leading = {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.card)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painterResource(R.drawable.ic_chevron),
                        contentDescription = "رجوع",
                        tint = palette.ink,
                        modifier = Modifier.size(18.dp).rotate(180f)
                    )
                }
            }
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            Box(Modifier.padding(horizontal = Space.m)) {
                Text(
                    "بنجيب عدد الأسماء من السيرفر لكل كود على حدة. مش بنعرض كل الأكواد اللي على السيرفر — ده محتاج صلاحية قايمة، وأي حد معاه مفتاح التطبيق يقدر يقراها. تقدر تضيف كود هنا وتشوف عدده من غير ما تربطه.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.ink2
                )
            }
            SettingCard("كود تشوفه") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.searchBg)
                        .padding(horizontal = Space.m),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (typed.isEmpty()) {
                        Text("كود المتجر (6 حروف)", style = MaterialTheme.typography.bodyMedium, color = palette.ink2)
                    }
                    androidx.compose.foundation.text.BasicTextField(
                        value = typed,
                        onValueChange = { v -> typed = v.uppercase().filter { it.isLetterOrDigit() }.take(6) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                        modifier = Modifier.weight(1f)
                    )
                }
                PrimaryButton("أضف وشوف", enabled = typed.length == 6) {
                    remember(codes + typed)
                    typed = ""
                }
            }
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(Space.m), contentAlignment = Alignment.Center) {
                    LinearProgressIndicator()
                }
            }
            if (info.isEmpty() && !loading) {
                EmptyNote("مفيش أكواد لسه", "أول ما تربط كود، هيظهر هنا بعدد أسمائه.")
            }
            info.forEach { row ->
                SettingCard(row.code) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (row.error.isEmpty()) Arabic.names(row.names) else row.error,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (row.error.isEmpty()) palette.ink else NotDoneRed,
                            modifier = Modifier.weight(1f)
                        )
                        if (row.current) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(DoneGreen.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("الحالي", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = DoneGreen)
                            }
                        }
                    }
                    if (row.error.isEmpty() && row.updatedAt > 0L) {
                        Text(
                            "آخر كتابة · ${timeText(row.updatedAt)} · نسخة ${row.rev}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.ink2
                        )
                    }
                }
            }
        }
    }
}

/**
 * راك المستلمين: كل واحدة اتعلّمت «استلم» بتتحفظ هنا، وراكها الأصلي محفوظ معاها
 * فتقدر ترجّعها لمكانها بضغطة.
 */
@Composable
internal fun ReceivedScreen(
    repo: LocatorRepo,
    staleDays: Int,
    labels: Map<Int, String>,
    onBack: () -> Unit,
    onEdit: (PersonName) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val names by repo.received().collectAsState(initial = emptyList())
    var undo by remember { mutableStateOf<List<PersonName>?>(null) }
    LaunchedEffect(undo) {
        if (undo != null) {
            kotlinx.coroutines.delay(5000)
            undo = null
        }
    }

    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "المستلمين",
            subtitle = "${Arabic.names(names.size)} · اللي استلمت بتتحفظ هنا",
            leading = {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.card)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painterResource(R.drawable.ic_chevron),
                        contentDescription = "رجوع",
                        tint = palette.ink,
                        modifier = Modifier.size(18.dp).rotate(180f)
                    )
                }
            }
        )

        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (names.isEmpty()) {
                EmptyNote(
                    "مفيش حد هنا",
                    "أي زبونة تسحبها «استلم» في البحث تتنقل هنا، وتقدر ترجّعها في أي وقت."
                )
            } else {
                CardBox {
                    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(names, key = { it.id }, contentType = { "person" }) { person ->
                            SwipeRow(
                                onSwipeRight = { onEdit(person) },
                                onSwipeLeft = {
                                    scope.launch { repo.unreceive(listOf(person)) }
                                    undo = listOf(person)
                                },
                                rightLabel = "تفاصيل",
                                leftLabel = "رجّع للراك"
                            ) {
                                PersonRow(
                                    person = person,
                                    query = "",
                                    staleDays = staleDays,
                                    label = labels[person.container] ?: "",
                                    onClick = { onEdit(person) },
                                    onToggle = {
                                        scope.launch { repo.unreceive(listOf(person)) }
                                        undo = listOf(person)
                                    }
                                )
                            }
                            if (person != names.last()) ThinDivider()
                        }
                    }
                }
            }
            undo?.let { people ->
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = Space.m, vertical = Space.s)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.ink)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "رجعت لراك ${people.first().container} — ${people.first().name}",
                        color = palette.bg,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "رجّع",
                        color = palette.bg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable {
                                scope.launch { repo.restorePeople(people) }
                                undo = null
                            }
                            .padding(start = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun ShippingRackScreen(
    repo: LocatorRepo,
    number: Int,
    label: String,
    staleDays: Int,
    names: List<PersonName>,
    onBack: () -> Unit,
    onEdit: (PersonName) -> Unit,
    onStatus: (PersonName, String) -> Unit
) {
    val palette = LocalPalette.current
    var filter by remember { mutableStateOf("all") }

    val shown = if (filter == "all") names else names.filter { it.status == filter }
    val counts = shippingStates.associate { (key, _) -> key to names.count { it.status == key } }

    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = if (label.isEmpty()) "الشحن والمرتجعات" else label,
            subtitle = "راك $number · ${Arabic.names(names.size)}",
            trailing = {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.card)
                        .clickable { onBack() }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) { Text("رجوع", style = MaterialTheme.typography.labelMedium, color = palette.ink2) }
            }
        )

        // counters: five equal tiles in one row
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.m),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CounterTile("الكل", names.size, palette.ink, Modifier.weight(1f))
            shippingStates.forEach { (key, short) ->
                CounterTile(short, counts[key] ?: 0, stateColour(key), Modifier.weight(1f))
            }
        }

        // segmented filter
        LazyRow(
            contentPadding = PaddingValues(horizontal = Space.m, vertical = Space.m),
            horizontalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            item {
                FilterPill("الكل", filter == "all", palette.ink) { filter = "all" }
            }
            items(shippingStates) { (key, short) ->
                FilterPill(short, filter == key, stateColour(key)) { filter = key }
            }
        }

        if (shown.isEmpty()) {
            EmptyNote(
                if (names.isEmpty()) "مفيش حاجة في الراك ده" else "مفيش حاجة بالحالة دي",
                if (names.isEmpty()) "أي اسم تحطه هنا هيظهر في القسم ده." else null
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = Space.m, end = Space.m, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(Space.s)
            ) {
                items(shown, key = { it.id }, contentType = { "person" }) { person ->
                    ShippingCard(
                        person = person,
                        staleDays = staleDays,
                        onClick = { onEdit(person) },
                        onStatus = { status -> onStatus(person, status) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CounterTile(label: String, value: Int, colour: Color, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("$value", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colour)
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            color = palette.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FilterPill(label: String, active: Boolean, colour: Color, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) colour else palette.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) Color.White else palette.ink2,
            maxLines = 1
        )
    }
}

@Composable
private fun ShippingCard(
    person: PersonName,
    staleDays: Int,
    onClick: () -> Unit,
    onStatus: (String) -> Unit
) {
    val palette = LocalPalette.current
    val known = person.addedAt > 0L
    val days = if (known) ((System.currentTimeMillis() - person.addedAt) / 86_400_000L).toInt() else 0
    val stale = known && staleDays > 0 && days > staleDays && person.status != "delivered"
    val colour = stateColour(person.status)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.card)
            .clickable(onClick = onClick)
            .padding(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                person.name,
                style = MaterialTheme.typography.titleMedium,
                color = palette.ink,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(colour.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    shippingStates.firstOrNull { it.first == person.status }?.second ?: "بدون حالة",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colour
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.xs)
        ) {
            Text(
                if (known) "بقالها $days يوم" else "تاريخ غير معروف",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink2,
                maxLines = 1
            )
            if (stale) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(NotDoneRed.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        "قعدت كتير",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NotDoneRed,
                        maxLines = 1
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            shippingStates.forEach { (key, short) ->
                val active = person.status == key
                val c = stateColour(key)
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) c else palette.searchBg)
                        .clickable { onStatus(key) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        short,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) Color.White else palette.ink2,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- log

@Composable
internal fun LogScreen(repo: LocatorRepo, scope: kotlinx.coroutines.CoroutineScope) {
    val palette = LocalPalette.current
    val rows by repo.log().collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "السجل",
            subtitle = if (rows.isEmpty()) null else "${rows.size} حركة",
            trailing = if (rows.isEmpty()) null else {
                {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.card)
                            .clickable { scope.launch { repo.clearLog() } }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) { Text("امسح", style = MaterialTheme.typography.labelMedium, color = palette.ink2) }
                }
            }
        )
        if (rows.isEmpty()) {
            EmptyNote("السجل فاضي", "كل إضافة أو حذف أو مزامنة بتتسجل هنا.")
        } else {
            CardBox {
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(rows, key = { it.id }) { entry ->
                        LogRow(entry, onUndo = { scope.launch { repo.undo(entry) } })
                        if (entry != rows.last()) ThinDivider()
                    }
                }
            }
            Spacer(Modifier.height(Space.m))
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry, onUndo: (() -> Unit)? = null) {
    val palette = LocalPalette.current
    val canUndo = onUndo != null && !entry.undone && (entry.before.isNotEmpty() || entry.after.isNotEmpty())
    RowItem(
        leading = { Avatar(entry.name.take(1).ifEmpty { "•" }) },
        title = actionLabel(entry.action) + " " + entry.name,
        subtitle = listOfNotNull(
            entry.container?.let { "راك $it" },
            entry.target?.let { "→ راك $it" },
            entry.device.ifEmpty { null },
            timeText(entry.at)
        ).joinToString(" · "),
        subtitleColor = if (entry.undone) palette.ink2.copy(alpha = 0.55f) else null,
        trailing = if (canUndo) {
            {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.tint.copy(alpha = 0.12f))
                        .clickable { onUndo?.invoke() }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text("رجّع", style = MaterialTheme.typography.labelMedium, color = palette.tint)
                }
            }
        } else if (entry.undone) {
            { Text("مترجّعة", fontSize = 11.sp, color = palette.ink2) }
        } else null
    )
}

private fun actionLabel(action: String): String = when (action) {
    "add" -> "إضافة"
    "delete" -> "حذف"
    "move" -> "نقل"
    "done" -> "استلمت"
    "undone" -> "رجعت ما استلمت"
    "delivered" -> "تم التسليم"
    "shipped" -> "اتشحت"
    "returned" -> "مرتجع"
    "ready" -> "جاهز للشحن"
    "undo" -> "تراجع عن"
    "sync" -> "مزامنة"
    "import" -> "استيراد"
    "unlink" -> "فصل الكود"
    "set-shipping" -> "تعيين راك الشحن"
    "unset-shipping" -> "إلغاء راك الشحن"
    else -> action
}

// ---------------------------------------------------------------- delivered

/** Everyone marked «استلم» leaves her rack and waits here; returning her puts her back. */
@Composable
internal fun DeliveredScreen(
    people: List<PersonName>,
    labels: Map<Int, String>,
    onBack: () -> Unit,
    onReturn: (PersonName) -> Unit
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "المستلمين",
            subtitle = "${people.size} زبونة استلمت",
            actions = {
                PillButton("رجوع") { onBack() }
            }
        )
        if (people.isEmpty()) {
            EmptyNote("مفيش مستلمين", "أي زبونة تعلّمها «استلم» هتظهر هنا وتسيب الراك.")
        } else {
            CardBox {
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(people, key = { it.id }) { person ->
                        RowItem(
                            leading = { Avatar(person.name.take(1)) },
                            title = person.name,
                            subtitle = buildString {
                                append("راك ${person.container}")
                                labels[person.container]?.takeIf { it.isNotEmpty() }?.let { append(" · $it") }
                                append(" · " + (if (person.addedAt > 0L) "بقالها " + ((System.currentTimeMillis() - person.addedAt) / 86_400_000L) + " يوم" else "تاريخ غير معروف"))
                            },
                            trailing = {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(DoneGreen.copy(alpha = 0.12f))
                                        .clickable { onReturn(person) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text("رجّعها للراك", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = DoneGreen)
                                }
                            }
                        )
                        if (person != people.last()) ThinDivider()
                    }
                }
            }
            Spacer(Modifier.height(Space.m))
        }
    }
}

// ---------------------------------------------------------------- sync

@Composable
internal fun SyncScreen(
    repo: LocatorRepo,
    scope: kotlinx.coroutines.CoroutineScope,
    context: Context,
    onOpenCodes: () -> Unit = {},
    onUpdateAvailable: (com.razmera.locator.data.UpdateInfo) -> Unit = {}
) {
    val palette = LocalPalette.current
    val settings by repo.settings().collectAsState(initial = null)
    val receivedCount by repo.receivedCount().collectAsState(initial = 0)
    var code by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var hasBackup by remember { mutableStateOf(repo.backupExists()) }
    // Read the real state so the switch never claims the bubble is off while it is on screen.
    var bubbleOn by remember { mutableStateOf(com.razmera.locator.OverlayController.isShowing()) }
    var preview by remember { mutableStateOf<com.razmera.locator.data.SyncPreview?>(null) }
    var confirmCode by remember { mutableStateOf("") }
    var nameCount by remember { mutableStateOf(0) }
    var step by remember { mutableStateOf(0) }
    val s: Settings? = settings
    val everyName by repo.allNamesFlow().collectAsState(initial = emptyList())
    LaunchedEffect(everyName) { nameCount = everyName.size }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        LargeHeader(title = "المزامنة", subtitle = "آخر مزامنة · ${timeText(s?.lastSync ?: 0L)}")

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.m)
                .padding(bottom = Space.s)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("١ الكود", "٢ النقل", "٣ النسخ والتنبيهات").forEachIndexed { index, label ->
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (step == index) palette.ink else Color.Transparent)
                        .clickable { step = index }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 12.sp,
                        fontWeight = if (step == index) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (step == index) palette.bg else palette.ink2,
                        maxLines = 1
                    )
                }
            }
        }

        if (step == 0) {
        SettingCard("كود المتجر") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s?.storeCode?.ifEmpty { "—" } ?: "—",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.ink,
                    modifier = Modifier.weight(1f)
                )
                PillButton("نسخ") {
                    val current = s?.storeCode ?: return@PillButton
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("كود المتجر", current))
                    Toast.makeText(context, "اتنسخ", Toast.LENGTH_SHORT).show()
                }
            }
        }

        SettingCard("اربط بجهاز تاني") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.searchBg)
                    .padding(horizontal = Space.m),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (code.isEmpty()) {
                    Text("كود المتجر (6 حروف)", style = MaterialTheme.typography.bodyMedium, color = palette.ink2)
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = code,
                    onValueChange = { value -> code = value.uppercase().filter { it.isLetterOrDigit() }.take(6) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                "الربط بيضيف اللي على الكود للأسماء اللي على التليفون — مفيش حاجة بتتمسح.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink2
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Box(Modifier.weight(1f)) {
                    PrimaryButton("اربط", enabled = !busy && code.length == 6) {
                        busy = true
                        scope.launch {
                            val result = repo.join(code)
                            status = result.fold({ "تم الربط: $it اسم" }, { it.message ?: "فشل الربط" })
                            busy = false
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    GhostButton("الأكواد", enabled = !busy) { onOpenCodes() }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status.isNotEmpty()) {
                Text(status, style = MaterialTheme.typography.bodySmall, color = palette.ink)
            }
        }

        }
        if (step == 1) {
        var exportOpen by remember { mutableStateOf(false) }
        var importOpen by remember { mutableStateOf(false) }
        var serverCount by remember { mutableStateOf(-1) }
        var reading by remember { mutableStateOf(false) }
        LaunchedEffect(step, nameCount) {
            if (step == 1) {
                reading = true
                serverCount = repo.previewSync().getOrNull()?.remoteTotal ?: -1
                reading = false
            }
        }

        // الرقمين قدام عينه فوق الزرارين، ومعاهم تصدير CSV للتأمين.
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.card)
                .padding(horizontal = Space.m, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "تليفونك: $nameCount — السحابة: " + if (serverCount >= 0) "$serverCount" else "؟",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.ink
                )
                Text(
                    when {
                        reading -> "بقرا السحابة…"
                        serverCount < 0 -> "مش قادر أقرا السحابة"
                        nameCount > serverCount -> "التليفون فيه ${nameCount - serverCount} اسم أكتر من السحابة"
                        nameCount == serverCount -> "العدد متساوي"
                        else -> "السحابة فيها ${serverCount - nameCount} اسم أكتر"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (serverCount >= 0 && nameCount > serverCount) NotDoneRed else palette.ink2
                )
            }
            PillButton("اقرأ") {
                reading = true
                scope.launch {
                    serverCount = repo.previewSync().getOrNull()?.remoteTotal ?: -1
                    reading = false
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = Space.s),
            horizontalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            Box(Modifier.weight(1f)) {
                GhostButton("تصدير CSV") {
                    scope.launch {
                        val file = repo.exportCsv()
                        if (file == null) {
                            android.widget.Toast.makeText(context, "مفيش أسماء تتصدّر", android.widget.Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        runCatching {
                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                context, "${context.packageName}.updates", file
                            )
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(android.content.Intent.createChooser(send, "تصدير الزبائن"))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(Space.m))

        SettingCard("تصدير · التليفون بيستبدل السحابة") {
            Text(
                "بيرفع الأسماء اللي على التليفون ويكتبها مكان اللي على السحابة. أي اسم على السحابة ومش على التليفون بيتشال من السحابة.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink2
            )
            Text("التليفون: $nameCount اسم", style = MaterialTheme.typography.bodyMedium, color = palette.ink)
            GhostButton("تصدير…", enabled = !busy && nameCount > 0) { exportOpen = true }
        }

        Spacer(Modifier.height(Space.m))

        SettingCard("جلب · السحابة بتستبدل التليفون") {
            Text(
                "بينزّل اللي على السحابة ويكتبه مكان اللي على التليفون. أي اسم على التليفون ومش على السحابة بيتشال من التليفون.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink2
            )
            val blocked = serverCount >= 0 && nameCount > serverCount
            if (blocked) {
                Text(
                    "الجلب مقفول: التليفون فيه $nameCount والسحابة فيها $serverCount. اعمل «تصدير» الأول.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NotDoneRed
                )
            }
            GhostButton(
                "جلب…",
                enabled = !busy && !blocked && s?.storeCode?.isNotBlank() == true
            ) { importOpen = true }
        }

        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = Space.s))
        if (status.isNotEmpty()) {
            Text(status, style = MaterialTheme.typography.bodySmall, color = palette.ink)
        }

        if (exportOpen) {
            ReplaceDialog(
                title = "تصدير؟",
                lines = buildList {
                    add("هيترفع $nameCount اسم من التليفون.")
                    if (serverCount >= 0) add("على السحابة دلوقتي $serverCount اسم.")
                    add("أي اسم على السحابة ومش على التليفون هيتشال من السحابة.")
                    add("الأسماء اللي على التليفون مش بتتمسح.")
                },
                confirm = "صدّر واستبدل",
                danger = false,
                onConfirm = {
                    exportOpen = false
                    busy = true
                    scope.launch {
                        val result = repo.exportAll()
                        status = result.fold({ "تم التصدير: $it اسم على السحابة" }, { "فشل التصدير: " + (it.message ?: "سبب غير معروف") })
                        serverCount = repo.previewSync().getOrNull()?.remoteTotal ?: serverCount
                        busy = false
                    }
                },
                onDismiss = { exportOpen = false }
            )
        }

        if (importOpen) {
            ReplaceDialog(
                title = "جلب؟",
                lines = buildList {
                    if (serverCount >= 0) add("اللي على السحابة: $serverCount اسم.")
                    add("اللي على التليفون: $nameCount اسم.")
                    if (serverCount >= 0 && nameCount > serverCount) {
                        add("خد بالك: التليفون فيه ${nameCount - serverCount} اسم أكتر من السحابة — الجلب هيمسحهم من التليفون.")
                    }
                    add("كل الأسماء اللي على التليفون هتتشال وتتبدل باللي على السحابة.")
                    add("هتتحفظ نسخة من اللي على التليفون الأول.")
                },
                confirm = "اجلب واستبدل",
                danger = true,
                onConfirm = {
                    importOpen = false
                    busy = true
                    scope.launch {
                        val result = repo.importAll()
                        status = result.fold({ "تم الجلب: $it اسم على التليفون" }, { "فشل الجلب: " + (it.message ?: "سبب غير معروف") })
                        busy = false
                    }
                },
                onDismiss = { importOpen = false }
            )
        }

        }

        if (step == 2) {
        SettingCard("مسح الكود من الجهاز") {
            Text(
                "ده بيفصل التليفون عن الكود الحالي ويديله كود جديد. الأسماء اللي على الجهاز بتفضل زي ما هي، ونسخة السحابة القديمة مش بتتمسح من هنا.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink2
            )
            val current = s?.storeCode.orEmpty()
            Text(
                if (nameCount > 0) "على الجهاز $nameCount اسم — هيفضلوا مكانهم" else "مفيش أسماء على الجهاز",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.searchBg)
                    .padding(horizontal = Space.m),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (confirmCode.isEmpty()) {
                    Text("اكتب الكود $current عشان تأكد", style = MaterialTheme.typography.bodySmall, color = palette.ink2)
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = confirmCode,
                    onValueChange = { confirmCode = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(6) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                    modifier = Modifier.weight(1f)
                )
            }
            GhostButton("امسح الكود واعمل جديد", enabled = confirmCode == current && current.isNotEmpty()) {
                busy = true
                scope.launch {
                    val result = repo.unlinkCode()
                    status = result.fold(
                        { "اتفصل الكود القديم واتعمل كود جديد — الأسماء $it زي ما هي" },
                        { "فشل: " + (it.message ?: "سبب غير معروف") }
                    )
                    confirmCode = ""
                    busy = false
                }
            }
        }

        SettingCard("تنبيه الأسماء القديمة") {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                listOf(0 to "قفل", 7 to "7 أيام", 14 to "14 يوم", 30 to "30 يوم").forEach { (days, label) ->
                    val active = (s?.staleDays ?: 0) == days
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) palette.ink else palette.searchBg)
                            .clickable { scope.launch { repo.setStaleDays(days) } }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) palette.bg else palette.ink2,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        SettingCard("النسخة الاحتياطية") {
            Text(
                if (hasBackup) "في نسخة محفوظة في Download/WhereCustomer" else "لسه مفيش نسخة على التليفون",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink2
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Box(Modifier.weight(1f)) {
                    GhostButton("اعمل نسخة") {
                        scope.launch {
                            repo.saveAll()
                            hasBackup = repo.backupExists()
                            status = "اتعملت نسخة احتياطية"
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    GhostButton("استعادة", enabled = hasBackup) {
                        scope.launch {
                            val count = repo.restoreNow()
                            status = if (count >= 0) "اترجعت $count اسم" else "مفيش نسخة تترجع"
                            hasBackup = repo.backupExists()
                        }
                    }
                }
            }
        }

        SettingCard("الفقاعة") {
            Text(
                "دايرة صغيرة تفضل فوق أي تطبيق. تدوس عليها تفتح بحث سريع من غير ما تسيب اللي بتعمله.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink2
            )
            GhostButton(if (bubbleOn) "اقفل الفقاعة" else "فعّل الفقاعة") {
                if (bubbleOn) {
                    com.razmera.locator.OverlayController.hide(context)
                    bubbleOn = false
                } else if (!android.provider.Settings.canDrawOverlays(context)) {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                    android.widget.Toast.makeText(
                        context,
                        "فعّل «الظهور فوق التطبيقات» وارجع دوس تاني",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                } else {
                    com.razmera.locator.OverlayController.show(context)
                    bubbleOn = true
                }
            }
        }

        SettingCard("المنطقة") {
            Text(
                "بيملأ خانة المنطقة للزباين اللي اسمها أو ملاحظتها فيها مدينة. تقدر تعدّلها بعد كده.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink2
            )
            GhostButton("اقترح مناطق فاضية") {
                scope.launch {
                    val filled = repo.applySuggestedAreas()
                    android.widget.Toast.makeText(
                        context,
                        if (filled > 0) "اتملت $filled" else "مفيش اقتراحات جديدة",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        SettingCard("تصدير") {
            GhostButton("تصدير Excel (CSV)") {
                scope.launch {
                    val file = repo.exportCsv()
                    if (file == null) {
                        android.widget.Toast.makeText(context, "مفيش أسماء تتصدّر", android.widget.Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    runCatching {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context, "${context.packageName}.updates", file
                        )
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(android.content.Intent.createChooser(send, "تصدير الزبائن"))
                    }
                }
            }
            GhostButton("تصدير الأسماء") {
                scope.launch {
                    val list = repo.allNames().sortedWith(compareBy({ it.container }, { it.name }))
                    val text = list.joinToString("\n") { "${it.name} - راك ${it.container}" }
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(android.content.Intent.createChooser(send, "تصدير الأسماء"))
                }
            }
        }

        SettingCard("التطبيق") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "النسخة ${com.razmera.locator.data.Updater.currentVersionName(context)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.ink,
                    modifier = Modifier.weight(1f)
                )
                PillButton("تحقق من التحديث") {
                    scope.launch {
                        val found = com.razmera.locator.data.Updater.check(context)
                        if (found != null) {
                            onUpdateAvailable(found)
                        } else {
                            android.widget.Toast.makeText(
                                context, "التطبيق محدّث", android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        }

        }
        Spacer(Modifier.height(Space.l))
    }
}

// ---------------------------------------------------------------- import

@Composable
private fun ImportScreen(repo: LocatorRepo, scope: kotlinx.coroutines.CoroutineScope, containerCount: Int) {
    val palette = LocalPalette.current
    var text by remember { mutableStateOf("") }
    var container by remember { mutableStateOf(1) }
    var status by remember { mutableStateOf("") }
    val lines = remember(text) { text.split("\n", ",").count { it.trim().isNotEmpty() } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        LargeHeader(title = "إضافة أسماء", subtitle = "راك $container · $lines اسم")
        LazyRow(
            contentPadding = PaddingValues(horizontal = Space.m),
            horizontalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            items((1..containerCount).toList()) { n ->
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (container == n) palette.ink else palette.card)
                        .clickable { container = n }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        "$n",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (container == n) palette.bg else palette.ink2
                    )
                }
            }
        }
        Spacer(Modifier.height(Space.m))
        Box(Modifier.padding(horizontal = Space.m)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.card)
                    .padding(Space.gutter),
                verticalAlignment = Alignment.Top
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp)
                )
                if (text.isEmpty()) {
                    Text("اسم\nاسم\nاسم", style = MaterialTheme.typography.bodyLarge, color = palette.ink2)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m)
        ) {
            Box(Modifier.weight(1f)) {
                PrimaryButton("استورد", enabled = lines > 0) {
                    scope.launch {
                        val n = repo.addMany(text, container)
                        status = "اتضاف $n اسم في راك $container"
                        text = ""
                    }
                }
            }
            Text("$lines اسم", style = MaterialTheme.typography.bodySmall, color = palette.ink2)
        }
        if (status.isNotEmpty()) {
            Text(status, style = MaterialTheme.typography.bodyMedium, color = palette.ink, modifier = Modifier.padding(horizontal = Space.gutter))
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- add sheet

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AddSheet(repo: LocatorRepo, count: Int, onClose: () -> Unit, preview: Boolean = false, fixedRack: Int? = null) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("add", Context.MODE_PRIVATE) }
    var text by remember { mutableStateOf("") }
    var area by remember { mutableStateOf("") }
    var container by remember(fixedRack) {
        mutableStateOf((fixedRack ?: prefs.getInt("lastRack", 1)).coerceIn(1, count.coerceAtLeast(1)))
    }
    // The rack that names get saved into is the one the sheet was opened for, not a stale copy.
    val targetRack = fixedRack ?: container
    var drafts by remember { mutableStateOf<List<com.razmera.locator.data.Draft>?>(null) }
    var similar by remember { mutableStateOf<PersonName?>(null) }
    var pendingLines by remember { mutableStateOf<List<String>>(emptyList()) }

    fun review(source: String) {
        val parsed = com.razmera.locator.data.Drafts.parse(source, count, targetRack)
        if (parsed.isEmpty()) {
            android.widget.Toast.makeText(context, "مقدرتش أطلع أسماء من الكلام — جرّب تاني", android.widget.Toast.LENGTH_LONG).show()
        } else {
            drafts = parsed
        }
    }

    val speech = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val words = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!words.isNullOrBlank()) review(words)
    }
    var counts by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var added by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val lines = remember(text) { text.split("\n", ",").count { it.trim().isNotEmpty() } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(count) { counts = repo.rackCounts() }

    val body: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (preview) Modifier.padding(top = 14.dp) else Modifier)
                .padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m)
        ) {
            if (preview) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(palette.ink2.copy(alpha = 0.3f))
                    )
                }
            }
            Text(
                if (fixedRack != null) "إضافة في راك $fixedRack" else "أضف أسماء",
                style = MaterialTheme.typography.titleLarge,
                color = palette.ink
            )
            if (fixedRack == null) androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.s)
            ) {
                (1..count).forEach { n ->
                    val active = container == n
                    val size = counts[n] ?: 0
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (active) palette.ink else palette.card)
                            .clickable { container = n }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "$n",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) palette.bg else palette.ink
                        )
                        Text(
                            if (size == 0) "فاضي" else "$size",
                            fontSize = 11.sp,
                            color = if (active) palette.bg.copy(alpha = 0.7f) else palette.ink2
                        )
                    }
                }
            }
            Box {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.card)
                        .padding(Space.gutter),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(Modifier.weight(1f)) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = text,
                            onValueChange = { text = it },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp).focusRequester(focus)
                        )
                        if (text.isEmpty()) Text("اسم\nاسم", style = MaterialTheme.typography.bodyLarge, color = palette.ink2)
                    }
                    MicButton(onText = { spoken ->
                        val clean = spoken.trim()
                        if (clean.isNotEmpty()) {
                            text = if (text.isBlank()) clean
                            else text.trimEnd().trimEnd(',', '\n').trimEnd() + "\n" + clean
                        }
                    })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) {
                    GhostButton("إضافة بالصوت") {
                        val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                            putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "قول الأسماء والراكات")
                        }
                        runCatching { speech.launch(intent) }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.card)
                    .padding(horizontal = Space.m),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (area.isEmpty()) {
                    Text("المنطقة (اختياري)", style = MaterialTheme.typography.bodyMedium, color = palette.ink2)
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = area,
                    onValueChange = { area = it.take(40) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.ink),
                    modifier = Modifier.weight(1f)
                )
            }
            if (added > 0) {
                Text(
                    "اتضاف ${Arabic.names(added)} — الشيت مفتوح، كمّل",
                    style = MaterialTheme.typography.bodySmall,
                    color = DoneGreen
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) {
                    PrimaryButton(if (lines > 0) "أضف $lines اسم" else "أضف", enabled = lines > 0) {
                        val batch = lines
                        prefs.edit().putInt("lastRack", targetRack).apply()
                        val rows = text.split("\n", ",").map { it.trim() }.filter { it.isNotEmpty() }
                        scope.launch {
                            val existing = repo.allNames()
                            val close = if (rows.size == 1) com.razmera.locator.data.Drafts.similar(rows.first(), existing) else null
                            if (close != null) {
                                similar = close
                                pendingLines = rows
                                return@launch
                            }
                            repo.addMany(text, targetRack, area)
                            text = ""
                            added += batch
                            counts = repo.rackCounts()
                            runCatching { focus.requestFocus() }
                        }
                    }
                }
                GhostButton("إلغاء", onClick = onClose)
            }
            Spacer(Modifier.height(Space.m))
        }
    }
    drafts?.let { list ->
        DraftReviewSheet(
            drafts = list,
            rackCount = count,
            onClose = { drafts = null },
            onSave = { final ->
                scope.launch {
                    val saved = repo.addDrafts(final)
                    drafts = null
                    added += saved
                    counts = repo.rackCounts()
                    android.widget.Toast.makeText(context, "اتضاف $saved", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
    similar?.let { match ->
        AlertDialog(
            onDismissRequest = { similar = null },
            title = { Text("فيه اسم قريب") },
            text = { Text("«${match.name} — راك ${match.container}». هي هي؟") },
            confirmButton = {
                Text(
                    "هي هي",
                    color = palette.ink,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable {
                            similar = null
                            pendingLines = emptyList()
                            onClose()
                        }
                        .padding(Space.s)
                )
            },
            dismissButton = {
                Text(
                    "واحدة تانية",
                    color = palette.ink2,
                    modifier = Modifier
                        .clickable {
                            val rows = pendingLines
                            similar = null
                            pendingLines = emptyList()
                            scope.launch {
                                repo.addMany(rows.joinToString("\n"), targetRack, area)
                                text = ""
                                counts = repo.rackCounts()
                            }
                        }
                        .padding(Space.s)
                )
            }
        )
    }
    if (preview) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = palette.bg) { body() }
    } else {
        ModalBottomSheet(
            onDismissRequest = onClose,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.bg
        ) { body() }
    }
}

/**
 * Mandatory review before anything read from speech or a photo is saved: every row can be
 * edited or deleted, and nothing is written until «ضيف الكل».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DraftReviewSheet(
    drafts: List<com.razmera.locator.data.Draft>,
    rackCount: Int,
    onClose: () -> Unit,
    onSave: (List<com.razmera.locator.data.Draft>) -> Unit
) {
    val palette = LocalPalette.current
    val rows = remember(drafts) { androidx.compose.runtime.mutableStateListOf<com.razmera.locator.data.Draft>().apply { addAll(drafts) } }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.bg
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.m)) {
            Text("راجع قبل الحفظ", style = MaterialTheme.typography.titleLarge, color = palette.ink)
            Text(
                "${Arabic.names(rows.size)} — عدّل أو امسح أي حاجة، ومفيش حاجة بتتحفظ لوحدها",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink2
            )
            Spacer(Modifier.height(Space.s))
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(rows.size) { index ->
                    val draft = rows[index]
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.card)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s)
                    ) {
                        Column(Modifier.weight(1f)) {
                            androidx.compose.foundation.text.BasicTextField(
                                value = draft.name,
                                onValueChange = { rows[index] = draft.copy(name = it) },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                                modifier = Modifier.fillMaxWidth()
                            )
                            androidx.compose.foundation.text.BasicTextField(
                                value = draft.area,
                                onValueChange = { rows[index] = draft.copy(area = it) },
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = palette.ink2),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                "راك",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.ink2
                            )
                            androidx.compose.foundation.text.BasicTextField(
                                value = draft.rack.toString(),
                                onValueChange = { value ->
                                    val number = value.filter { it.isDigit() }.take(3).toIntOrNull()
                                    if (number != null && number in 1..rackCount) rows[index] = draft.copy(rack = number)
                                },
                                textStyle = MaterialTheme.typography.labelLarge.copy(color = palette.ink),
                                modifier = Modifier.width(34.dp)
                            )
                        }
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { rows.removeAt(index) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_trash),
                                contentDescription = "امسح",
                                tint = palette.ink2,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(Space.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) {
                    PrimaryButton("ضيف الكل (${rows.size})", enabled = rows.isNotEmpty()) { onSave(rows.toList()) }
                }
                GhostButton("إلغاء", onClick = onClose)
            }
            Spacer(Modifier.height(Space.m))
        }
    }
}

// ---------------------------------------------------------------- customer sheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomerSheet(
    repo: LocatorRepo,
    person: PersonName,
    rackCount: Int,
    onClose: () -> Unit,
    duplicates: List<PersonName> = emptyList()
) {
    val palette = LocalPalette.current
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.bg
    ) {
        CustomerSheetContent(repo, person, rackCount, onClose, duplicates = duplicates)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CustomerSheetContent(
    repo: LocatorRepo,
    person: PersonName,
    rackCount: Int,
    onClose: () -> Unit,
    duplicates: List<PersonName> = emptyList(),
    preview: Boolean = false
) {
    val palette = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var name by remember { mutableStateOf(person.name) }
    var rack by remember { mutableStateOf(person.container.coerceAtLeast(1)) }
    var done by remember { mutableStateOf(person.done) }
    var area by remember { mutableStateOf(person.area) }
    var phone by remember { mutableStateOf(person.phone) }
    val suggested = remember(name, person.note) {
        if (area.isEmpty()) com.razmera.locator.data.Areas.suggest(name, person.note) else null
    }
    val scope = rememberCoroutineScope()

    Column(
        Modifier
            .fillMaxWidth()
            .then(if (preview) Modifier.padding(top = 14.dp) else Modifier)
            .padding(horizontal = Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.m)
    ) {
        if (preview) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.ink2.copy(alpha = 0.3f))
                )
            }
        }
        if (duplicates.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFFFF4E5))
                    .padding(horizontal = Space.m, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "الاسم ده موجود كمان في " +
                        duplicates.map { "راك ${it.container}" }.distinct().sorted().joinToString(" و"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF92400E)
                )
                Text(
                    "التطبيق مش بيدمجهم لوحده — لو هما نفس الزبونة، امسح واحدة منهم.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF92400E)
                )
            }
        }
        Text("بيانات الزبونة", style = MaterialTheme.typography.titleLarge, color = palette.ink)

        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.card)
                .padding(horizontal = Space.gutter, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = false,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                modifier = Modifier.weight(1f)
            )
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable { copyRackLine(context, person) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_copy),
                    contentDescription = "انسخ الاسم والراك",
                    tint = palette.ink2,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.card)
                .padding(horizontal = Space.gutter),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (area.isEmpty()) {
                Text("المنطقة (اختياري)", style = MaterialTheme.typography.bodyLarge, color = palette.ink2)
            }
            androidx.compose.foundation.text.BasicTextField(
                value = area,
                onValueChange = { area = it.take(40) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.card)
                .padding(horizontal = Space.gutter),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (phone.isEmpty()) {
                Text("الموبايل (اختياري)", style = MaterialTheme.typography.bodyLarge, color = palette.ink2)
            }
            androidx.compose.foundation.text.BasicTextField(
                value = phone,
                onValueChange = { phone = com.razmera.locator.data.Phones.clean(it) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                modifier = Modifier.weight(1f)
            )
            if (com.razmera.locator.data.Phones.valid(phone)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.ink)
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(com.razmera.locator.data.Phones.whatsapp(phone))
                                    )
                                )
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text("واتساب", style = MaterialTheme.typography.labelMedium, color = palette.bg)
                }
            }
        }
        if (suggested != null) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.searchBg)
                    .clickable { area = suggested }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("مقترح: $suggested", style = MaterialTheme.typography.labelMedium, color = palette.ink2)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            listOf(true to "استلم", false to "ما استلم").forEach { (value, label) ->
                val active = done == value
                val colour = if (value) DoneGreen else NotDoneRed
                Box(
                    Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (active) colour.copy(alpha = 0.14f) else palette.card)
                        .clickable { done = value },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) colour else palette.ink2
                    )
                }
            }
        }

        Text("انقلها لراك", style = MaterialTheme.typography.labelMedium, color = palette.ink2)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            (1..rackCount).toList().forEach { n ->
                val active = rack == n
                val colour = rackColor(n)
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) colour else palette.card)
                        .clickable { rack = n }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        "$n",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) Color.White else palette.ink2
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) {
                PrimaryButton("حفظ") {
                    scope.launch {
                        repo.updateCustomer(person, name, rack, done, area, phone)
                        onClose()
                    }
                }
            }
            Box {
                GhostButton("حذف") {
                    scope.launch {
                        repo.remove(person)
                        onClose()
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.m))
    }
}
