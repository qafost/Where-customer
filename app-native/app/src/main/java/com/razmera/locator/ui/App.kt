package com.razmera.locator.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
    Containers("الكونتينرات", R.drawable.ic_box),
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
        Box(Modifier.fillMaxSize()) {
            when {
                openContainer != null -> ContainerScreen(
                    repo = repo,
                    number = openContainer!!,
                    onBack = { openContainer = null }
                )
                tab == Tab.Search -> SearchScreen(
                    query = query,
                    onQuery = { query = it },
                    results = results,
                    total = total,
                    containerCount = containerCount,
                    onOpen = { openContainer = it },
                    onGoSync = { tab = Tab.Sync },
                    dark = dark,
                    onToggleTheme = onToggleTheme
                )
                tab == Tab.Containers -> ContainersScreen(
                    count = containerCount,
                    repo = repo,
                    total = total,
                    onOpen = { openContainer = it }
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
}

@Composable
private fun FloatingTabBar(current: Tab, onSelect: (Tab) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val tabs = listOf(Tab.Search, Tab.Containers, Tab.Log, Tab.Sync)
    val index = tabs.indexOf(current).coerceAtLeast(0)
    val slide by animateFloatAsState(
        targetValue = index.toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "tabSlide"
    )
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Space.m, vertical = Space.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Separate round add button, outside the glass pill (lands on the right in RTL).
        Box(
            Modifier
                .size(56.dp)
                .shadow(10.dp, CircleShape, clip = false)
                .clip(CircleShape)
                .background(palette.card.copy(alpha = 0.92f))
                .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                .clickable { onAdd() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(R.drawable.ic_plus),
                contentDescription = "أضف أسماء",
                tint = palette.ink,
                modifier = Modifier.size(24.dp)
            )
        }

        // The glass pill itself.
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .height(64.dp)
                .shadow(16.dp, CircleShape, clip = false)
                .clip(CircleShape)
                .background(palette.card.copy(alpha = 0.74f))
                .border(1.dp, Color.White.copy(alpha = 0.62f), CircleShape)
        ) {
            val itemWidth = maxWidth / tabs.size
            // The white disc that slides between items.
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = -(itemWidth * slide) + itemWidth / 2 - 24.dp)
                    .size(48.dp)
                    .shadow(6.dp, CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(palette.card)
            )
            Row(Modifier.fillMaxSize()) {
                tabs.forEach { item ->
                    val active = item == current
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { onSelect(item) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(item.icon),
                            contentDescription = item.label,
                            tint = if (active) palette.ink else palette.ink2,
                            modifier = Modifier.size(24.dp)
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
    query: String,
    onQuery: (String) -> Unit,
    results: List<PersonName>,
    total: Int,
    containerCount: Int,
    onOpen: (Int) -> Unit,
    onGoSync: () -> Unit,
    dark: Boolean,
    onToggleTheme: () -> Unit
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "أين الزبونة؟",
            subtitle = "$total اسم · $containerCount كونتينر",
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

        when {
            total == 0 && query.isBlank() -> Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(Space.l))
                EmptyNote("لسه مفيش أسماء على التليفون", "اربط التطبيق بكود المتجر وتلاقي كل الأسماء هنا.")
                Spacer(Modifier.height(Space.m))
                Box(Modifier.padding(horizontal = Space.m)) {
                    PrimaryButton("اربط بكود المتجر", onClick = onGoSync)
                }
            }
            query.isBlank() -> Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(Space.l))
                EmptyNote("دوّر على زبونة", "اكتب جزء من الاسم.")
            }
            results.isEmpty() -> Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(Space.l))
                EmptyNote("مفيش حد بالاسم ده", "جرّب جزء تاني من الاسم.")
            }
            else -> {
                Text(
                    "${results.size} نتيجة",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.ink2,
                    modifier = Modifier.padding(start = Space.gutter + 4.dp, top = Space.m, bottom = Space.s)
                )
                CardBox {
                    LazyColumn(contentPadding = PaddingValues(bottom = 104.dp)) {
                        items(results, key = { it.id }) { person ->
                            PersonRow(person, query) { onOpen(person.container) }
                            if (person != results.last()) ThinDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonRow(person: PersonName, query: String, onClick: () -> Unit) {
    RowItem(
        leading = { Avatar(person.name.take(1), tinted = person.container > 0) },
        title = person.name,
        subtitle = if (person.container > 0) "كونتينر ${person.container}" else "شحن ومرتجعات",
        trailing = { if (person.done) Icon(painterResource(R.drawable.ic_check), contentDescription = "اتسلمت", tint = LocalPalette.current.tint, modifier = Modifier.size(20.dp)) },
        onClick = onClick
    )
}

// ---------------------------------------------------------------- containers

@Composable
private fun ContainersScreen(count: Int, repo: Repo, total: Int, onOpen: (Int) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        LargeHeader(title = "الكونتينرات", subtitle = "$count كونتينر · $total اسم")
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
                ContainerTile(number = number, size = names.size, onClick = { onOpen(number) })
            }
        }
    }
}

@Composable
private fun ContainerTile(number: Int, size: Int, onClick: () -> Unit) {
    val palette = LocalPalette.current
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
            color = if (empty) palette.ink2.copy(alpha = 0.55f) else palette.ink
        )
        Spacer(Modifier.height(6.dp))
        if (empty) {
            Text("فاضي", style = MaterialTheme.typography.bodySmall, color = palette.ink2.copy(alpha = 0.55f))
        } else {
            Pill("$size اسم", tinted = true)
        }
    }
}

@Composable
private fun ContainerScreen(repo: Repo, number: Int, onBack: () -> Unit) {
    val palette = LocalPalette.current
    val names by repo.inContainer(number).collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize()) {
        LargeHeader(
            title = "كونتينر $number",
            subtitle = "${names.size} اسم",
            trailing = {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.card)
                        .clickable { onBack() }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text("رجوع", style = MaterialTheme.typography.labelMedium, color = palette.ink2) }
            }
        )
        if (names.isEmpty()) {
            EmptyNote("الكونتينر ده فاضي", "ضيف أسماء فيه من تبويب إضافة.")
        } else {
            CardBox {
                LazyColumn(contentPadding = PaddingValues(bottom = 104.dp)) {
                    items(names, key = { it.id }) { person ->
                        PersonRow(person, "") { }
                        if (person != names.last()) ThinDivider()
                    }
                }
            }
            Spacer(Modifier.height(Space.m))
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
            entry.container?.let { "كونتينر $it" },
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
        LargeHeader(title = "إضافة أسماء", subtitle = "كونتينر $container · $lines اسم")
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
                        status = "اتضاف $n اسم في كونتينر $container"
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
