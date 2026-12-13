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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.razmera.locator.R
import com.razmera.locator.data.LogEntry
import com.razmera.locator.data.PersonName
import com.razmera.locator.data.Repo
import com.razmera.locator.data.Settings
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Tab(val label: String, val icon: Int) {
    Search("بحث", R.drawable.ic_search),
    Containers("الراكات", R.drawable.ic_box),
    Log("السجل", R.drawable.ic_clock),
    Sync("المزامنة", R.drawable.ic_refresh),
    Import("إضافة", R.drawable.ic_plus)
}

private fun timeText(at: Long): String =
    if (at <= 0L) "—" else SimpleDateFormat("d MMM · h:mm a", Locale("ar")).format(Date(at))

@Composable
fun LocatorApp(repo: Repo, dark: Boolean, onToggleTheme: () -> Unit) {
    var tab by remember { mutableStateOf(Tab.Search) }
    var query by remember { mutableStateOf("") }
    var openContainer by remember { mutableStateOf<Int?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PersonName?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        repo.ensureSettings()
        repo.restoreFromBackupIfEmpty()
    }

    val results by repo.search(query).collectAsState(initial = emptyList())
    val total by repo.count().collectAsState(initial = 0)
    val settings by repo.settings().collectAsState(initial = null)
    val containerCount = settings?.containerCount ?: 13
    val palette = LocalPalette.current

    Box(Modifier.fillMaxSize().background(palette.bg)) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(tab, openContainer) {
                    var drag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = {
                            if (openContainer == null) {
                                val order = listOf(Tab.Search, Tab.Containers, Tab.Log, Tab.Sync)
                                val at = order.indexOf(tab)
                                if (drag < -60f && at in 0 until order.size - 1) tab = order[at + 1]
                                else if (drag > 60f && at > 0) tab = order[at - 1]
                            }
                        }
                    ) { _, delta -> drag += delta }
                }
        ) {
            when {
                openContainer != null -> ContainerScreen(
                    repo = repo,
                    number = openContainer!!,
                    rackCount = containerCount,
                    onBack = { openContainer = null },
                    onToggleDone = { person -> scope.launch { repo.setDone(person, !person.done) } },
                    onEdit = { editing = it }
                )
                tab == Tab.Search -> SearchScreen(
                    repo = repo,
                    staleDays = settings?.staleDays ?: 0,
                    query = query,
                    onQuery = { query = it },
                    results = results,
                    total = total,
                    containerCount = containerCount,
                    onOpen = { openContainer = it },
                    onGoSync = { tab = Tab.Sync },
                    onToggleDone = { person -> scope.launch { repo.setDone(person, !person.done) } },
                    dark = dark,
                    onToggleTheme = onToggleTheme
                )
                tab == Tab.Containers -> ContainersScreen(
                    count = containerCount,
                    repo = repo,
                    total = total,
                    onOpen = { openContainer = it },
                    onAddRack = { scope.launch { repo.addRack() } }
                )
                tab == Tab.Log -> LogScreen(repo, scope)
                tab == Tab.Sync -> SyncScreen(repo, scope, context)
                tab == Tab.Import -> ImportScreen(repo, scope, containerCount)
            }
        }
        FloatingTabBar(
            current = if (openContainer != null) Tab.Containers else tab,
            onSelect = { tab = it; openContainer = null },
            onAdd = { showAdd = true },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    if (showAdd) {
        AddSheet(repo, containerCount, onClose = { showAdd = false })
    }
    editing?.let { person ->
        CustomerSheet(
            repo = repo,
            person = person,
            rackCount = containerCount,
            onClose = { editing = null }
        )
    }
}

@Composable
private fun FloatingTabBar(current: Tab, onSelect: (Tab) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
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
private fun SearchScreen(
    repo: Repo,
    query: String,
    onQuery: (String) -> Unit,
    results: List<PersonName>,
    total: Int,
    containerCount: Int,
    staleDays: Int,
    onOpen: (Int) -> Unit,
    onGoSync: () -> Unit,
    onToggleDone: (PersonName) -> Unit,
    dark: Boolean,
    onToggleTheme: () -> Unit
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var sort by remember { mutableStateOf(prefs.getString("sort", "az") ?: "az") }
    var recent by remember { mutableStateOf(prefs.getString("recent", "") ?: "") }
    val recentList = remember(recent) { recent.split("|").filter { it.isNotBlank() }.take(5) }
    var stale by remember { mutableStateOf(0) }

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
        else results.filter { it.name.startsWith(query.trim(), ignoreCase = true) }.take(3)
    }

    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "أين الزبونة؟",
            subtitle = "$total اسم · $containerCount راك",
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
        SearchField(query = query, onQuery = onQuery)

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
                            "$stale اسم قديم من أكتر من $staleDays يوم — راجعهم.",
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
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Space.m, vertical = Space.s),
                    horizontalArrangement = Arrangement.spacedBy(Space.s)
                ) {
                    items(suggestions) { person ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(palette.searchBg)
                                .clickable { rememberQuery(person.name); onQuery(person.name) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) { Text(person.name, style = MaterialTheme.typography.labelMedium, color = palette.ink) }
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
            if (sorted.isEmpty()) {
                EmptyNote("مفيش حد بالبحث ده", "جرّب اسم تاني، أو رقم الراك، أو كلمة من الملاحظة.")
            } else {
                CardBox {
                    LazyColumn(contentPadding = PaddingValues(bottom = 104.dp)) {
                        items(sorted, key = { it.id }) { person ->
                            PersonRow(
                                person = person,
                                query = query,
                                onClick = { rememberQuery(query); onOpen(person.container) },
                                onToggle = { onToggleDone(person) }
                            )
                            if (person != sorted.last()) ThinDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonRow(
    person: PersonName,
    query: String,
    onClick: () -> Unit,
    onToggle: (() -> Unit)? = null,
    selected: Boolean? = null
) {
    val colour = rackColor(person.container)
    RowItem(
        leading = {
            if (selected != null) {
                Box(
                    Modifier
                        .size(Size.avatar)
                        .background(if (selected) BrandPink else paletteOf().searchBg, CircleShape),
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
                Box(
                    Modifier
                        .size(Size.avatar)
                        .background(colour.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(person.name.take(1), style = MaterialTheme.typography.titleMedium, color = colour)
                }
            }
        },
        title = person.name,
        subtitle = if (person.container > 0) "راك ${person.container}" else "شحن ومرتجعات",
        trailing = { if (selected == null) StatusBadge(person.done, onToggle) else Unit },
        onClick = onClick
    )
}

@Composable
private fun paletteOf() = LocalPalette.current

// ---------------------------------------------------------------- containers

@Composable
private fun ContainersScreen(count: Int, repo: Repo, total: Int, onOpen: (Int) -> Unit, onAddRack: () -> Unit) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "الراكات",
            subtitle = "$count راك · $total اسم",
            trailing = {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.ink)
                        .clickable { onAddRack() }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_plus), contentDescription = null, tint = palette.bg, modifier = Modifier.size(18.dp))
                    Text("راك جديد", style = MaterialTheme.typography.labelMedium, color = palette.bg)
                }
            }
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(start = Space.m, end = Space.m, bottom = 104.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(count) { index ->
                val number = index + 1
                val names by repo.inContainer(number).collectAsState(initial = emptyList())
                ContainerTile(
                    number = number,
                    size = names.size,
                    doneCount = names.count { it.done },
                    onClick = { onOpen(number) }
                )
            }
        }
    }
}

@Composable
private fun ContainerTile(number: Int, size: Int, doneCount: Int, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val colour = rackColor(number)
    val empty = size == 0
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
                Text("$size اسم", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colour)
                if (doneCount > 0) Text("· $doneCount ✓", fontSize = 11.sp, color = DoneGreen)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContainerScreen(
    repo: Repo,
    number: Int,
    rackCount: Int,
    onBack: () -> Unit,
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
    var note by remember { mutableStateOf("") }

    val shown = when (filter) {
        1 -> names.filter { it.done }
        2 -> names.filter { !it.done }
        else -> names
    }
    val delivered = names.count { it.done }

    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "راك $number",
            subtitle = "${names.size} اسم · $delivered استلم",
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.card)
                            .clickable {
                                selecting = !selecting
                                selected.clear()
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            if (selecting) "إلغاء" else "تحديد",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.ink2
                        )
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.card)
                            .clickable { onBack() }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) { Text("رجوع", style = MaterialTheme.typography.labelMedium, color = palette.ink2) }
                }
            }
        )

        Row(
            Modifier.padding(horizontal = Space.m).padding(bottom = Space.s),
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

        if (shown.isEmpty()) {
            EmptyNote(
                if (names.isEmpty()) "الراك ده فاضي" else "مفيش حد بالحالة دي",
                if (names.isEmpty()) "ضيف أسماء فيه من تبويب إضافة." else null
            )
        } else {
            CardBox {
                LazyColumn(contentPadding = PaddingValues(bottom = if (selecting) 170.dp else 104.dp)) {
                    items(shown, key = { it.id }) { person ->
                        val isSelected = selected.contains(person.id)
                        PersonRow(
                            person = person,
                            query = "",
                            selected = if (selecting) isSelected else null,
                            onClick = {
                                if (selecting) {
                                    if (isSelected) selected.remove(person.id) else selected.add(person.id)
                                } else onEdit(person)
                            },
                            onToggle = { onToggleDone(person) }
                        )
                        if (person != shown.last()) ThinDivider()
                    }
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
                Text("انقل ${selected.size} اسم لراك", style = MaterialTheme.typography.titleLarge, color = palette.ink)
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

// ---------------------------------------------------------------- log

@Composable
private fun LogScreen(repo: Repo, scope: kotlinx.coroutines.CoroutineScope) {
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
                LazyColumn(contentPadding = PaddingValues(bottom = 104.dp)) {
                    items(rows, key = { it.id }) { entry ->
                        LogRow(entry)
                        if (entry != rows.last()) ThinDivider()
                    }
                }
            }
            Spacer(Modifier.height(Space.m))
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry) {
    val palette = LocalPalette.current
    RowItem(
        leading = { Avatar(entry.name.take(1).ifEmpty { "•" }) },
        title = actionLabel(entry.action) + " " + entry.name,
        subtitle = listOfNotNull(
            entry.container?.let { "راك $it" },
            entry.device.ifEmpty { null },
            timeText(entry.at)
        ).joinToString(" · ")
    )
}

private fun actionLabel(action: String): String = when (action) {
    "add" -> "إضافة"
    "delete" -> "حذف"
    "sync" -> "مزامنة"
    "import" -> "استيراد"
    else -> action
}

// ---------------------------------------------------------------- sync

@Composable
private fun SyncScreen(repo: Repo, scope: kotlinx.coroutines.CoroutineScope, context: Context) {
    val palette = LocalPalette.current
    val settings by repo.settings().collectAsState(initial = null)
    var code by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var hasBackup by remember { mutableStateOf(repo.backupExists()) }
    val s: Settings? = settings

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        LargeHeader(
            title = "المزامنة",
            subtitle = "آخر مزامنة · ${timeText(s?.lastSync ?: 0L)}"
        )
        CardBox {
            RowItem(
                leading = { Avatar("", square = true, tinted = true) },
                title = s?.storeCode?.ifEmpty { "—" } ?: "—",
                subtitle = "كود المتجر · اضغط للنسخ",
                trailing = { Pill("نسخ") },
                onClick = {
                    val c = s?.storeCode ?: return@RowItem
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("كود المتجر", c))
                    Toast.makeText(context, "اتنسخ", Toast.LENGTH_SHORT).show()
                }
            )
        }

        SectionLabel("اربط بجهاز تاني")
        Box(Modifier.padding(horizontal = Space.m)) {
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
                    value = code,
                    onValueChange = { v -> code = v.uppercase().filter { it.isLetterOrDigit() }.take(6) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                    modifier = Modifier.weight(1f)
                )
                if (code.isEmpty()) Text("كود المتجر (6 حروف)", style = MaterialTheme.typography.bodyLarge, color = palette.ink2)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.m),
            horizontalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            Box(Modifier.weight(1f)) {
                PrimaryButton("اربط", enabled = !busy && code.length == 6) {
                    busy = true
                    scope.launch {
                        val r = repo.join(code)
                        status = r.fold({ "تم الربط: $it اسم" }, { it.message ?: "فشل الربط" })
                        busy = false
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                GhostButton("زامن دلوقتي", enabled = !busy) {
                    busy = true
                    scope.launch {
                        val r = repo.sync()
                        status = r.fold({ "اتزامن: $it اسم" }, { it.message ?: "فشلت المزامنة" })
                        busy = false
                    }
                }
            }
        }
        if (status.isNotEmpty()) {
            Text(
                status,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.ink,
                modifier = Modifier.padding(horizontal = Space.gutter)
            )
        }

        SectionLabel("تنبيه الأسماء القديمة")
        CardBox {
            RowItem(
                leading = { Avatar("", square = true) },
                title = if ((s?.staleDays ?: 0) > 0) "تنبيه بعد ${s?.staleDays} يوم" else "التنبيه مقفول",
                subtitle = "بيفكرك بالأسماء اللي عدّت ومحدش علّمها استلم",
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        listOf(0 to "قفل", 7 to "7", 14 to "14", 30 to "30").forEach { (days, label) ->
                            val active = (s?.staleDays ?: 0) == days
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (active) palette.ink else palette.searchBg)
                                    .clickable { scope.launch { repo.setStaleDays(days) } }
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
                }
            )
        }

        SectionLabel("النسخة الاحتياطية")
        CardBox {
            RowItem(
                leading = { Avatar("", square = true) },
                title = if (hasBackup) "في نسخة على التليفون" else "لسه مفيش نسخة",
                subtitle = "Download/WhereCustomer"
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.m),
            horizontalArrangement = Arrangement.spacedBy(Space.s)
        ) {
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
                        val n = repo.restoreNow()
                        status = if (n >= 0) "اترجعت $n اسم" else "مفيش نسخة تترجع"
                        hasBackup = repo.backupExists()
                    }
                }
            }
        }
        Box(Modifier.padding(horizontal = Space.m)) {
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
    }
}

// ---------------------------------------------------------------- import

@Composable
private fun ImportScreen(repo: Repo, scope: kotlinx.coroutines.CoroutineScope, containerCount: Int) {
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
        Spacer(Modifier.height(104.dp))
    }
}

// ---------------------------------------------------------------- add sheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSheet(repo: Repo, count: Int, onClose: () -> Unit) {
    val palette = LocalPalette.current
    var text by remember { mutableStateOf("") }
    var container by remember { mutableStateOf(1) }
    val scope = rememberCoroutineScope()
    val lines = remember(text) { text.split("\n", ",").count { it.trim().isNotEmpty() } }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.bg
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m)
        ) {
            Text("أضف أسماء", style = MaterialTheme.typography.titleLarge, color = palette.ink)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                items((1..count).toList()) { n ->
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
                    androidx.compose.foundation.text.BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp)
                    )
                    if (text.isEmpty()) Text("اسم\nاسم", style = MaterialTheme.typography.bodyLarge, color = palette.ink2)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) {
                    PrimaryButton(if (lines > 0) "أضف $lines اسم" else "أضف", enabled = lines > 0) {
                        scope.launch { repo.addMany(text, container); onClose() }
                    }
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
private fun CustomerSheet(repo: Repo, person: PersonName, rackCount: Int, onClose: () -> Unit) {
    val palette = LocalPalette.current
    var name by remember { mutableStateOf(person.name) }
    var rack by remember { mutableStateOf(person.container.coerceAtLeast(1)) }
    var done by remember { mutableStateOf(person.done) }
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.bg
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m)
        ) {
            Text("بيانات الزبونة", style = MaterialTheme.typography.titleLarge, color = palette.ink)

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
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                    modifier = Modifier.weight(1f)
                )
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
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                items((1..rackCount).toList()) { n ->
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
                            repo.updateCustomer(person, name, rack, done)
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
}
