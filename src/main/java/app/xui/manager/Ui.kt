package app.xui.manager

import android.text.format.Formatter
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Green = Color(0xFF52C41A)
private val Red = Color(0xFFFF4D4F)
private val Orange = Color(0xFFFAAD14)

// Colors taken from the 3x-ui panel theme (frontend/src/hooks/useTheme.tsx)
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFF2468E5), onPrimary = Color.White,
        primaryContainer = Color(0xFF0958D9), onPrimaryContainer = Color.White,
        secondaryContainer = Color(0xFF2D2F37), background = Color(0xFF1A1B1F), surface = Color(0xFF1A1B1F),
        surfaceContainer = Color(0xFF15161A), surfaceContainerHighest = Color(0xFF23252B),
        outlineVariant = Color(0xFF383B44), onSurfaceVariant = Color(0xFFA6A9B3)
    ) else lightColorScheme(
        primary = Color(0xFF0958D9), primaryContainer = Color(0xFF0958D9), onPrimaryContainer = Color.White,
        secondaryContainer = Color(0xFFE6F0FF), background = Color(0xFFF4F5F7), surface = Color(0xFFF4F5F7),
        surfaceContainer = Color.White, surfaceContainerHighest = Color.White, outlineVariant = Color(0xFFE3E5EA)
    )
    MaterialTheme(colors, content = content)
}

@Composable
private fun Panelled(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    modifier.fillMaxWidth(), RoundedCornerShape(20.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
) { Column(Modifier.padding(16.dp), content = content) }

@Composable
fun App(store: Store) {
    var servers by remember { mutableStateOf(store.load()) }
    var editing by remember { mutableStateOf<Server?>(null) }
    var web by remember { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val results = remember { mutableStateMapOf<String, Result<Status>>() }
    val countries = remember { mutableStateMapOf<String, String>() }
    val owner = LocalLifecycleOwner.current
    fun update(l: List<Server>) {
        servers.filter { it !in l }.forEach { results.remove(it.id); countries.remove(it.id) }
        servers = l; store.save(l)
    }
    LaunchedEffect(servers) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            servers.forEach { s ->
                launch {
                    while (true) {
                        val r = runCatching { fetchStatus(s) }
                        results[s.id] = r
                        if (s.country.isEmpty() && r.isSuccess) countryFor(s, r.getOrNull()?.ip)?.let { countries[s.id] = it }
                        delay(10_000)
                    }
                }
            }
        }
    }

    editing?.let { s ->
        Editor(s, { editing = null }) { new ->
            update(if (servers.any { it.id == new.id }) servers.map { if (it.id == new.id) new else it } else servers + new)
            editing = null
        }
        return
    }

    Scaffold(
        modifier = Modifier.padding(bottom = if (web != null) 56.dp else 0.dp),
        contentWindowInsets = WindowInsets(0),
        floatingActionButton = {
            if (tab == 0) ExtendedFloatingActionButton({ editing = Server() }, containerColor = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add))
            }
        },
        bottomBar = {
            NavigationBar(windowInsets = WindowInsets(0)) {
                listOf(R.string.dash to Icons.Default.Home, R.string.settings to Icons.Default.Settings, R.string.about to Icons.Default.Info)
                    .forEachIndexed { i, (title, icon) ->
                        NavigationBarItem(tab == i, { tab = i }, { Icon(icon, null) }, label = { Text(stringResource(title)) })
                    }
            }
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.logo), null, Modifier.size(44.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("XUI Manager", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }
            when (tab) {
                0 -> {
                    if (servers.isEmpty()) item { Panelled { Text(stringResource(R.string.empty)) } }
                    else item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Count(R.string.online, results.values.count { it.isSuccess }, Green, Modifier.weight(1f))
                            Count(R.string.offline, results.values.count { it.isFailure }, Red, Modifier.weight(1f))
                        }
                    }
                    items(servers, key = { it.id }) { s ->
                        ServerCard(s, results[s.id], countries[s.id] ?: s.country,
                            { web = s.url }, { editing = s }, { update(servers - s) })
                    }
                }
                1 -> item {
                    Panelled {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            listOf("fa" to "فارسی", "en" to "English").forEach { (tag, label) ->
                                Button({ AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }, Modifier.weight(1f)) { Text(label) }
                            }
                        }
                    }
                }
                else -> item {
                    Panelled {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(painterResource(R.drawable.logo), null, Modifier.size(128.dp))
                            Text("XUI Manager 0.1", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
    web?.let { key(it) { Panel(it) { web = null } } }
}

@Composable
private fun Count(label: Int, n: Int, color: Color, modifier: Modifier) = Panelled(modifier) {
    Text("$n", color = color, fontSize = 28.sp, fontWeight = FontWeight.Bold)
    Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ServerCard(s: Server, r: Result<Status>?, cc: String, open: () -> Unit, edit: () -> Unit, delete: () -> Unit) = Panelled {
    var menu by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    val st = r?.getOrNull()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val dot = if (r == null) muted else if (r.isSuccess) Green else Red
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(flag(cc), fontSize = 28.sp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(s.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(st?.ip ?: "N/A", color = muted, fontSize = 13.sp)
        }
        Row(Modifier.clip(CircleShape).background(dot.copy(alpha = .15f)).padding(10.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (r == null) R.string.loading else if (r.isSuccess) R.string.online else R.string.offline), color = dot, fontSize = 12.sp)
        }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, null) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text(stringResource(R.string.edit)) }, { menu = false; edit() })
                DropdownMenuItem({ Text(stringResource(R.string.del)) }, { menu = false; ask = true })
            }
        }
    }
    r?.exceptionOrNull()?.let { Text(stringResource(errorText(it)), color = Red) }
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.SpaceEvenly) {
        Gauge("CPU", st?.cpu); Gauge("RAM", st?.ram); Gauge("Disk", st?.disk)
    }
    val ctx = LocalContext.current
    fun size(v: Long?) = v?.let { Formatter.formatShortFileSize(ctx, it) } ?: "N/A"
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text("↑ ${size(st?.sent)}", color = muted)
        Text("↓ ${size(st?.recv)}", color = muted)
    }
    HorizontalDivider(Modifier.padding(vertical = 10.dp))
    Text("Xray: ${st?.xray ?: "N/A"}", color = when (st?.xray) { "running" -> Green; "error" -> Red; "stop" -> Orange; else -> muted })
    Text("Panel: ${st?.version ?: "N/A"}", color = muted)
    Button(open, Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(12.dp)) { Text(stringResource(R.string.panel)) }
    if (ask) AlertDialog({ ask = false },
        confirmButton = { TextButton({ ask = false; delete() }) { Text(stringResource(R.string.del)) } },
        dismissButton = { TextButton({ ask = false }) { Text(stringResource(R.string.cancel)) } },
        text = { Text(stringResource(R.string.confirm)) })
}

@Composable
private fun Gauge(label: String, v: Int?) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    val p by animateFloatAsState((v ?: 0).coerceIn(0, 100) / 100f, tween(700), label = label)
    val color = when { (v ?: 0) >= 90 -> Red; (v ?: 0) >= 70 -> Orange; else -> MaterialTheme.colorScheme.primary }
    val track = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 8.dp.toPx()
            val box = Size(size.width - w, size.height - w)
            val stroke = Stroke(w, cap = StrokeCap.Round)
            drawArc(track, 135f, 270f, false, Offset(w / 2, w / 2), box, style = stroke)
            if (p > 0f) drawArc(color, 135f, 270f * p, false, Offset(w / 2, w / 2), box, style = stroke)
        }
        Text(v?.let { "$it%" } ?: "N/A", fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
}
