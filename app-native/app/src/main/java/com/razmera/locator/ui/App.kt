package com.razmera.locator.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.razmera.locator.data.LogEntry
import com.razmera.locator.data.PersonName
import com.razmera.locator.data.Repo
import com.razmera.locator.data.Settings
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Tab(val label: String, val icon: ImageVector) {
    Search("بحث", Icons.Default.Search),
    Containers("الكونتينرات", Icons.Default.List),
    Log("السجل", Icons.Default.DateRange),
    Sync("المزامنة", Icons.Default.Refresh),
    Import("استيراد", Icons.Default.Add)
}

private fun timeText(at: Long): String =
    if (at <= 0L) "—" else SimpleDateFormat("d MMM · h:mm a", Locale("ar")).format(Date(at))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocatorApp(repo: Repo) {
    var tab by remember { mutableStateOf(Tab.Search) }
    var query by remember { mutableStateOf("") }
    var openContainer by remember { mutableStateOf<Int?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Column {
                        Text(
                            if (openContainer != null) "كونتينر $openContainer" else "أين الزبونة؟",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Spacer(Modifier.height(Space.xs))
                        Text(
                            "$total اسم · $containerCount كونتينر",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    if (openContainer != null) {
                        IconButton(onClick = { openContainer = null }, modifier = Modifier.size(Size.touch)) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "رجوع")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showHelp = true }, modifier = Modifier.size(Size.touch)) {
                        Icon(Icons.Default.Info, contentDescription = "مساعدة")
                    }
                    IconButton(onClick = { showAdd = true }, modifier = Modifier.size(Size.touch)) {
                        Icon(Icons.Default.Add, contentDescription = "أضف أسماء")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item && openContainer == null,
                        onClick = { tab = item; openContainer = null },
                        icon = { Icon(item.icon, contentDescription = null) },
                        label = { Text(item.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                openContainer != null -> ContainerScreen(repo, openContainer!!, onBack = { openContainer = null })
                tab == Tab.Search -> SearchScreen(
                    query = query,
                    onQuery = { query = it },
                    results = results,
                    onOpen = { openContainer = it },
                    total = total,
                    onGoSync = { tab = Tab.Sync }
                )
                tab == Tab.Containers -> ContainersScreen(containerCount, repo, onOpen = { openContainer = it })
                tab == Tab.Log -> LogScreen(repo, scope)
                tab == Tab.Sync -> SyncScreen(repo, scope, context)
                tab == Tab.Import -> ImportScreen(repo, scope, containerCount)
            }
        }
    }

    if (showAdd) {
        AddSheet(repo, containerCount, onClose = { showAdd = false })
    }
    if (showHelp) {
        HelpSheet(onClose = { showHelp = false })
    }
}

// ---------------------------------------------------------------- shared pieces

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(Space.m), content = content)
    }
}

@Composable
private fun EmptyState(title: String, body: String, icon: ImageVector = Icons.Default.Search) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(Space.m))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.xs))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun highlighted(name: String, query: String): AnnotatedString {
    val q = query.trim()
    val accent = MaterialTheme.colorScheme.secondaryContainer
    val onAccent = MaterialTheme.colorScheme.onSecondaryContainer
    return buildAnnotatedString {
        if (q.isEmpty()) {
            append(name)
            return@buildAnnotatedString
        }
        val at = name.indexOf(q, ignoreCase = true)
        if (at < 0) {
            append(name)
            return@buildAnnotatedString
        }
        append(name.substring(0, at))
        withStyle(SpanStyle(background = accent, color = onAccent, fontWeight = FontWeight.Bold)) {
            append(name.substring(at, at + q.length))
        }
        append(name.substring(at + q.length))
    }
}

@Composable
private fun Avatar(text: String, square: Boolean = false) {
    Box(
        Modifier
            .size(Size.avatar)
            .background(
                MaterialTheme.colorScheme.surfaceVariant,
                if (square) MaterialTheme.shapes.small else CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NameRow(
    person: PersonName,
    query: String,
    onClick: () -> Unit
) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Size.row)
                .padding(horizontal = Space.m, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m)
        ) {
            Avatar(person.name.take(1))
            Column(Modifier.weight(1f)) {
                Text(
                    highlighted(person.name, query),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1
                )
                Spacer(Modifier.height(Space.xs))
                Text(
                    if (person.container > 0) "كونتينر ${person.container}" else "شحن ومرتجعات",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (person.done) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = "اتسلمت",
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun ListDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = Space.m + Size.avatar + Space.m),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

// ---------------------------------------------------------------- search

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchScreen(
    query: String,
    onQuery: (String) -> Unit,
    results: List<PersonName>,
    onOpen: (Int) -> Unit,
    total: Int,
    onGoSync: () -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.m, vertical = Space.s)
                .heightIn(min = Size.touch),
            placeholder = { Text("اسم الزبونة") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }, modifier = Modifier.size(Size.touch)) {
                        Icon(Icons.Default.Clear, contentDescription = "امسح")
                    }
                }
            },
            shape = MaterialTheme.shapes.extraLarge,
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() })
        )

        when {
            query.isBlank() && total == 0 -> Column(Modifier.fillMaxSize()) {
                EmptyState(
                    title = "لسه مفيش أسماء",
                    body = "اربط التطبيق بكود المتجر وهتلاقي الأسماء كلها هنا على طول."
                )
                Button(
                    onClick = onGoSync,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.m).heightIn(min = Size.touch)
                ) { Text("اربط بكود المتجر") }
            }
            query.isBlank() -> EmptyState(
                title = "دوّر على زبونة",
                body = "اكتب أول حرفين من الاسم وهتلاقيها في أنهي كونتينر. عندك $total اسم محفوظ على التليفون."
            )
            results.isEmpty() -> EmptyState(
                title = "مفيش حد بالاسم ده",
                body = "جرّب تكتب جزء تاني من الاسم، أو شوف الكونتينرات بنفسك.",
                icon = Icons.Default.Info
            )
            else -> {
                Text(
                    "${results.size} نتيجة",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Space.m, vertical = Space.xs)
                )
                LazyColumn(Modifier.fillMaxSize()) {
                    items(results, key = { it.id }) { person ->
                        NameRow(person, query, onClick = { onOpen(person.container) })
                        ListDivider()
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- containers

@Composable
private fun ContainersScreen(count: Int, repo: Repo, onOpen: (Int) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items((1..count).toList()) { number ->
            val names by repo.inContainer(number).collectAsState(initial = emptyList())
            Surface(onClick = { onOpen(number) }, color = MaterialTheme.colorScheme.surface) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = Size.row)
                        .padding(horizontal = Space.m, vertical = Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.m)
                ) {
                    Avatar("$number", square = true)
                    Column(Modifier.weight(1f)) {
                        Text("كونتينر $number", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(Space.xs))
                        Text(
                            if (names.isEmpty()) "فاضي" else "${names.size} اسم",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            ListDivider()
        }
    }
}

@Composable
private fun ContainerScreen(repo: Repo, number: Int, onBack: () -> Unit) {
    val names by repo.inContainer(number).collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize()) {
        Text(
            "${names.size} اسم في الكونتينر ده",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Space.m, vertical = Space.s)
        )
        if (names.isEmpty()) {
            EmptyState(
                title = "الكونتينر ده فاضي",
                body = "ضيف أسماء فيه من زرار + فوق، أو انقلها من الاستيراد.",
                icon = Icons.Default.List
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(names, key = { it.id }) { person ->
                    NameRow(person, "", onClick = { })
                    ListDivider()
                }
            }
        }
    }
}

// ---------------------------------------------------------------- log

@Composable
private fun LogScreen(repo: Repo, scope: kotlinx.coroutines.CoroutineScope) {
    val rows by repo.log().collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize()) {
        if (rows.isEmpty()) {
            EmptyState(
                title = "السجل فاضي",
                body = "كل إضافة أو حذف أو مزامنة بتتسجل هنا بالوقت.",
                icon = Icons.Default.DateRange
            )
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${rows.size} حركة",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { scope.launch { repo.clearLog() } }, modifier = Modifier.heightIn(min = Size.touch)) {
                    Text("امسح السجل")
                }
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { it.id }) { entry ->
                    LogRow(entry)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Size.row)
            .padding(horizontal = Space.m, vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m)
    ) {
        Avatar(entry.name.take(1).ifEmpty { "•" })
        Column(Modifier.weight(1f)) {
            Text(
                actionLabel(entry.action) + " " + entry.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1
            )
            Spacer(Modifier.height(Space.xs))
            Text(
                listOfNotNull(
                    entry.container?.let { "كونتينر $it" },
                    entry.device.ifEmpty { null },
                    timeText(entry.at)
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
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
    val settings by repo.settings().collectAsState(initial = null)
    var code by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var hasBackup by remember { mutableStateOf(repo.backupExists()) }
    val s: Settings? = settings

    Column(
        Modifier
            .fillMaxSize()
            .padding(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.m)
    ) {
        SectionCard {
            Text("كود المتجر", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.s))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s?.storeCode?.ifEmpty { "—" } ?: "—",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        val c = s?.storeCode ?: return@TextButton
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("كود المتجر", c))
                        Toast.makeText(context, "اتنسخ", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.heightIn(min = Size.touch)
                ) { Text("انسخ") }
            }
            Spacer(Modifier.height(Space.xs))
            Text(
                "أي موبايل تاني يكتب الكود ده يشوف نفس الأسماء.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        OutlinedTextField(
            value = code,
            onValueChange = { code = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(6) },
            label = { Text("اربط بكود موجود") },
            modifier = Modifier.fillMaxWidth().heightIn(min = Size.touch),
            singleLine = true,
            shape = MaterialTheme.shapes.small
        )

        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        val r = repo.join(code)
                        status = r.fold({ "تم الربط: $it اسم" }, { it.message ?: "فشل الربط" })
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.heightIn(min = Size.touch)
            ) { Text("اربط") }
            OutlinedButton(
                onClick = {
                    busy = true
                    scope.launch {
                        val r = repo.sync()
                        status = r.fold({ "اتزامن: $it اسم" }, { it.message ?: "فشلت المزامنة" })
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.heightIn(min = Size.touch)
            ) { Text("زامن دلوقتي") }
        }

        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotEmpty()) {
            SectionCard {
                Text(status, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Text(
            "آخر مزامنة: ${timeText(s?.lastSync ?: 0L)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SectionCard {
            Text("النسخة الاحتياطية", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Space.xs))
            Text(
                if (hasBackup) "في نسخة محفوظة على التليفون في Download/Razmera." else "لسه مفيش نسخة محفوظة على التليفون.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Space.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            repo.saveAll()
                            hasBackup = repo.backupExists()
                            status = "اتعملت نسخة احتياطية"
                        }
                    },
                    modifier = Modifier.heightIn(min = Size.touch)
                ) { Text("اعمل نسخة") }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val n = repo.restoreNow()
                            status = if (n >= 0) "اترجعت $n اسم" else "مفيش نسخة تترجع"
                            hasBackup = repo.backupExists()
                        }
                    },
                    enabled = hasBackup,
                    modifier = Modifier.heightIn(min = Size.touch)
                ) { Text("استعادة") }
            }
        }
    }
}

// ---------------------------------------------------------------- import

@Composable
private fun ImportScreen(repo: Repo, scope: kotlinx.coroutines.CoroutineScope, containerCount: Int) {
    var text by remember { mutableStateOf("") }
    var container by remember { mutableStateOf(1) }
    var status by remember { mutableStateOf("") }
    val lines = remember(text) { text.split("\n", ",").count { it.trim().isNotEmpty() } }

    Column(
        Modifier
            .fillMaxSize()
            .padding(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.m)
    ) {
        Text("الصق الأسماء سطر سطر، واختار الكونتينر.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            items((1..containerCount).toList()) { n ->
                FilterChip(
                    selected = container == n,
                    onClick = { container = n },
                    label = { Text("$n") }
                )
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("الأسماء") },
            placeholder = { Text("اسم\nاسم\nاسم") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
            shape = MaterialTheme.shapes.small
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = {
                    scope.launch {
                        val n = repo.addMany(text, container)
                        status = "اتضاف $n اسم في كونتينر $container"
                        text = ""
                    }
                },
                enabled = lines > 0,
                modifier = Modifier.heightIn(min = Size.touch)
            ) { Text("استورد") }
            Spacer(Modifier.width(Space.m))
            Text("$lines اسم", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------------------------------------------------------------- sheets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSheet(repo: Repo, count: Int, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var container by remember { mutableStateOf(1) }
    val scope = rememberCoroutineScope()
    val lines = remember(text) { text.split("\n", ",").count { it.trim().isNotEmpty() } }

    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m)
        ) {
            Text("أضف أسماء", style = MaterialTheme.typography.titleLarge)
            Text(
                "اختار الكونتينر، والصق الأسماء سطر سطر.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                items((1..count).toList()) { n ->
                    FilterChip(
                        selected = container == n,
                        onClick = { container = n },
                        label = { Text("$n") }
                    )
                }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("الأسماء") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                shape = MaterialTheme.shapes.small
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { scope.launch { repo.addMany(text, container); onClose() } },
                    enabled = lines > 0,
                    modifier = Modifier.weight(1f).heightIn(min = Size.touch)
                ) { Text(if (lines > 0) "أضف $lines اسم" else "أضف") }
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = Size.touch)) { Text("إلغاء") }
            }
            Spacer(Modifier.height(Space.m))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HelpSheet(onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m)
        ) {
            Text("إزاي تستخدمه", style = MaterialTheme.typography.titleLarge)
            listOf(
                "اكتب جزء من اسم الزبونة في البحث، والتطبيق يقولك الكونتينر على طول.",
                "تبويب الكونتينرات بيعرض كل كونتينر وفيه كام اسم.",
                "زرار + بيضيف أسماء في كونتينر بسرعة.",
                "المزامنة بتخلي الأسماء على أكتر من موبايل بنفس كود المتجر.",
                "كل حاجة محفوظة على التليفون، والتطبيق شغال من غير نت."
            ).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(line, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Button(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().heightIn(min = Size.touch)
            ) { Text("تمام") }
            Spacer(Modifier.height(Space.m))
        }
    }
}
