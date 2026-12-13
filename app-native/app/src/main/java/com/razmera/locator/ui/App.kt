package com.razmera.locator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.razmera.locator.data.PersonName
import com.razmera.locator.data.Repo
import kotlinx.coroutines.launch

private val Space1 = 4.dp
private val Space2 = 8.dp
private val Space3 = 16.dp
private val Space4 = 24.dp
private val Space5 = 32.dp
private val RowHeight = 72.dp
private val TouchTarget = 48.dp
private val Gutter = 16.dp

enum class Tab(val label: String) { Search("بحث"), Containers("الكونتينرات"), Log("السجل"), Sync("المزامنة"), Import("استيراد") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocatorApp(repo: Repo) {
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            when {
                                openContainer != null -> "كونتينر ${openContainer}"
                                else -> "أين الزبونة؟"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        Text("$total اسم · ${settings?.containerCount ?: 13} كونتينر", fontSize = 12.sp)
                    }
                },
                navigationIcon = {
                    if (openContainer != null) {
                        IconButton(onClick = { openContainer = null }, modifier = Modifier.size(TouchTarget)) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "رجوع")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showAdd = true }, modifier = Modifier.size(TouchTarget)) {
                        Icon(Icons.Default.Add, contentDescription = "أضف أسماء")
                    }
                    IconButton(onClick = { }, modifier = Modifier.size(TouchTarget)) {
                        Icon(Icons.Default.Info, contentDescription = "مساعدة")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item; openContainer = null },
                        icon = { Icon(Icons.Default.Search, contentDescription = null) },
                        label = { Text(item.label, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                openContainer != null -> ContainerScreen(repo, openContainer!!, onOpen = { openContainer = it })
                tab == Tab.Search -> SearchScreen(query, { query = it }, results, onOpen = { openContainer = it }, total = total)
                tab == Tab.Containers -> ContainersScreen(settings?.containerCount ?: 13, repo, onOpen = { openContainer = it })
                tab == Tab.Log -> LogScreen(repo)
                tab == Tab.Sync -> SyncScreen(repo, scope, context)
                tab == Tab.Import -> ImportScreen(repo, scope)
            }
        }
    }

    if (showAdd) {
        AddSheet(repo, settings?.containerCount ?: 13, onClose = { showAdd = false })
    }
}

@Composable
private fun SearchScreen(query: String, onQuery: (String) -> Unit, results: List<PersonName>, onOpen: (Int) -> Unit, total: Int) {
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = Space2).heightIn(min = TouchTarget),
            placeholder = { Text("اسم الزبونة") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            shape = RoundedCornerShape(28.dp),
            singleLine = true
        )
        if (query.isBlank()) {
            Box(Modifier.fillMaxSize().padding(Gutter), contentAlignment = Alignment.TopCenter) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space2)) {
                    Spacer(Modifier.height(Space5))
                    Text("دوّر على زبونة", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("اكتب أول حرفين من الاسم وهتلاقيها في أنهي كونتينر.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            Text("${results.size} نتيجة", modifier = Modifier.padding(horizontal = Gutter, vertical = Space1), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.fillMaxSize()) {
                items(results, key = { it.id }) { person ->
                    NameRow(person, onClick = { onOpen(person.container) })
                }
            }
        }
    }
}

@Composable
private fun NameRow(person: PersonName, onClick: () -> Unit, trailing: @Composable (() -> Unit)? = null) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = RowHeight).padding(horizontal = Gutter, vertical = Space2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space3)
        ) {
            Box(
                Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) { Text(person.name.take(1), fontWeight = FontWeight.Bold) }
            Column(Modifier.weight(1f)) {
                Text(person.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (person.container > 0) "كونتينر ${person.container}" else "شحن ومرتجعات",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (trailing != null) trailing()
            if (person.done) Icon(Icons.Default.Check, contentDescription = "اتسلمت", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ContainersScreen(count: Int, repo: Repo, onOpen: (Int) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items((1..count).toList()) { number ->
            val names by repo.inContainer(number).collectAsState(initial = emptyList())
            Surface(onClick = { onOpen(number) }, color = MaterialTheme.colorScheme.surface) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = RowHeight).padding(horizontal = Gutter, vertical = Space2),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space3)
                ) {
                    Box(
                        Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) { Text("$number", fontWeight = FontWeight.Bold) }
                    Column(Modifier.weight(1f)) {
                        Text("كونتينر $number", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (names.isEmpty()) "فاضي" else "${names.size} اسم", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun ContainerScreen(repo: Repo, number: Int, onOpen: (Int) -> Unit) {
    val names by repo.inContainer(number).collectAsState(initial = emptyList())
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text("${names.size} اسم", modifier = Modifier.padding(Gutter), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(names, key = { it.id }) { person ->
            NameRow(person, onClick = { })
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun LogScreen(repo: Repo) {
    val rows by repo.log().collectAsState(initial = emptyList())
    LazyColumn(Modifier.fillMaxSize()) {
        items(rows, key = { it.id }) { entry ->
            Column(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = Space3)) {
                Text("${entry.action} ${entry.name}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(entry.container?.let { "كونتينر $it" }, entry.device).joinToString(" · "),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun SyncScreen(repo: Repo, scope: kotlinx.coroutines.CoroutineScope, context: android.content.Context) {
    val settings by repo.settings().collectAsState(initial = null)
    var code by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(Gutter), verticalArrangement = Arrangement.spacedBy(Space3)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(Space3), verticalArrangement = Arrangement.spacedBy(Space2)) {
                Text("كود المتجر", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(settings?.storeCode ?: "—", fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                Text("أي موبايل تاني يكتب الكود ده يشوف نفس الأسماء.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.uppercase().take(6) },
            label = { Text("اربط بكود موجود") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space2)) {
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        val r = repo.join(code)
                        status = r.fold({ "تم الربط: $it اسم" }, { it.message ?: "فشل" })
                        busy = false
                    }
                },
                modifier = Modifier.heightIn(min = TouchTarget)
            ) { Text("اربط") }
            OutlinedButton(
                onClick = {
                    busy = true
                    scope.launch {
                        val r = repo.sync()
                        status = r.fold({ "اتزامن: $it اسم" }, { it.message ?: "فشل" })
                        busy = false
                    }
                },
                modifier = Modifier.heightIn(min = TouchTarget)
            ) { Text("زامن دلوقتي") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotEmpty()) Text(status, fontSize = 13.sp)
        val last = settings?.lastSync ?: 0L
        Text(
            if (last > 0) "آخر مزامنة: " + java.text.SimpleDateFormat("d MMM · h:mm a", java.util.Locale("ar")).format(java.util.Date(last))
            else "لسه ما اتعملتش مزامنة.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ImportScreen(repo: Repo, scope: kotlinx.coroutines.CoroutineScope) {
    var text by remember { mutableStateOf("") }
    var container by remember { mutableStateOf("1") }
    var status by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(Gutter), verticalArrangement = Arrangement.spacedBy(Space3)) {
        OutlinedTextField(
            value = container,
            onValueChange = { container = it.filter { ch -> ch.isDigit() }.take(3) },
            label = { Text("رقم الكونتينر") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("الصق الأسماء سطر سطر") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp)
        )
        Button(
            onClick = {
                scope.launch {
                    val n = repo.addMany(text, container.toIntOrNull() ?: 1)
                    status = "اتضاف $n اسم"
                    text = ""
                }
            },
            modifier = Modifier.heightIn(min = TouchTarget)
        ) { Text("استورد") }
        if (status.isNotEmpty()) Text(status, fontSize = 13.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSheet(repo: Repo, count: Int, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var container by remember { mutableStateOf(1) }
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().padding(Gutter), verticalArrangement = Arrangement.spacedBy(Space3)) {
            Text("أضف أسماء في كونتينر $container", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(Space2), modifier = Modifier.fillMaxWidth()) {
                (1..minOf(count, 6)).forEach { n ->
                    FilterChip(selected = container == n, onClick = { container = n }, label = { Text("$n") })
                }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("الصق الأسماء سطر سطر") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Space2)) {
                Button(
                    onClick = {
                        scope.launch { repo.addMany(text, container); onClose() }
                    },
                    modifier = Modifier.heightIn(min = TouchTarget)
                ) { Text("أضف") }
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = TouchTarget)) { Text("إلغاء") }
            }
            Spacer(Modifier.height(Space4))
        }
    }
}
