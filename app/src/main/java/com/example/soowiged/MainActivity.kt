package com.example.soowiged

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.soowiged.ui.theme.SoowigedTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    // The news ID from a tapped notification. Null when none.
    private val pendingNewsId = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readNewsId(intent)
        setContent {
            SoowigedTheme {
                AppScreen(
                    pendingNewsId = pendingNewsId.value,
                    onPendingHandled = { pendingNewsId.value = null }
                )
            }
        }
    }

    // Called when the app is already open and a notification is tapped.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readNewsId(intent)
    }

    // Reads the ID from a link like soowiged://news/ID
    private fun readNewsId(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "soowiged" && data.host == "news") {
            val id = data.lastPathSegment
            if (!id.isNullOrBlank()) {
                pendingNewsId.value = id
            }
        }
    }
}

@Composable
fun AppScreen(
    pendingNewsId: String? = null,
    onPendingHandled: () -> Unit = {}
) {
    var tab by remember { mutableStateOf(0) }
    // BTC is the last coin in the list, so it opens first
    var selected by remember { mutableStateOf(Coins.list.last()) }

    // One ViewModel shared by the Charts tab, the Indicators tab and its editor
    val indicatorsVm: IndicatorsViewModel = viewModel()
    var showEditor by remember { mutableStateOf(false) }

    // Keep the ViewModel in sync with the opened coin
    LaunchedEffect(selected) { indicatorsVm.setSymbol(selected) }

    // When a notification ID arrives, jump to the News tab
    LaunchedEffect(pendingNewsId) {
        if (pendingNewsId != null) {
            showEditor = false
            tab = 1
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            if (!showEditor) {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Text("\uD83D\uDCC8") },
                        label = { Text("Charts") }
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Text("\uD83D\uDCF0") },
                        label = { Text("News") }
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        icon = { Text("\uD83D\uDCCA") },
                        label = { Text("Indicators") }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            when {
                showEditor -> IndicatorEditorScreen(
                    vm = indicatorsVm,
                    onClose = { showEditor = false }
                )
                tab == 0 -> ChartsScreen(
                    selected = selected,
                    onSelect = { selected = it },
                    vm = indicatorsVm
                )
                tab == 1 -> NewsScreen(
                    pendingNewsId = pendingNewsId,
                    onPendingHandled = onPendingHandled
                )
                else -> IndicatorsScreen(
                    vm = indicatorsVm,
                    onAdd = {
                        indicatorsVm.startNewIndicator()
                        showEditor = true
                    },
                    onEdit = { id ->
                        indicatorsVm.startEditing(id)
                        showEditor = true
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartsScreen(
    selected: String,
    onSelect: (String) -> Unit,
    vm: IndicatorsViewModel
) {
    var candles by remember { mutableStateOf<List<Candle>?>(null) }
    var chart by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var indicatorErrors by remember { mutableStateOf<List<String>>(emptyList()) }

    // Zoom and scroll state. endOffset = how many candles we are scrolled back from the latest.
    var visibleCount by remember { mutableStateOf(80f) }
    var endOffset by remember { mutableStateOf(0f) }
    var chartWidthPx by remember { mutableStateOf(1000) }
    // CHANGED: real size of the chart area on screen, so the bitmap is drawn at exactly that size.
    var chartHeightPx by remember { mutableStateOf(700) }

    // Indicator results are kept so zooming does not re-run the scripts.
    var results by remember { mutableStateOf<List<IndicatorResult>>(emptyList()) }

    val rows by vm.rows.collectAsState()
    val enabled = rows.filter { it.enabled }.map { it.indicator }

    // 1) Load candles when the coin changes, then refresh every 30 seconds.
    LaunchedEffect(selected) {
        candles = null
        chart = null
        error = null
        results = emptyList()
        visibleCount = 80f
        endOffset = 0f
        while (true) {
            try {
                val list = withContext(Dispatchers.IO) {
                    BinanceApi.getCandles(selected, 1000)
                }
                candles = list
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Could not load data: ${e.message}"
            }
            delay(30_000)
        }
    }

    // 2) Run the indicators on ALL candles whenever candles or enabled indicators change.
    LaunchedEffect(candles, enabled) {
        val list = candles ?: return@LaunchedEffect
        val errors = mutableListOf<String>()
        val newResults = mutableListOf<IndicatorResult>()
        val indicatorCandles = list.map {
            IndicatorCandle(it.time, it.open, it.high, it.low, it.close, 0.0)
        }
        for (ind in enabled) {
            try {
                newResults.add(IndicatorEngine.run(ind.code, indicatorCandles))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IndicatorScriptException) {
                errors.add("${ind.name}: ${e.message}")
            } catch (e: Exception) {
                errors.add("${ind.name}: ${e.message}")
            }
        }
        indicatorErrors = errors
        results = newResults
    }

    // 3) Redraw the picture whenever candles, results, zoom, scroll or chart size change.
    // CHANGED: chartWidthPx and chartHeightPx added to the keys, and the bitmap is drawn at that size.
    LaunchedEffect(candles, results, visibleCount, endOffset, chartWidthPx, chartHeightPx) {
        val list = candles ?: return@LaunchedEffect
        val count = visibleCount.toInt().coerceIn(10, list.size)
        val start = (list.size - count - endOffset.toInt()).coerceIn(0, list.size - count)
        chart = withContext(Dispatchers.Default) {
            ChartDrawer.draw(
                list, Coins.shortName(selected), chartWidthPx, chartHeightPx,
                results, start, count
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(Coins.list) { pair ->
                FilterChip(
                    selected = pair == selected,
                    onClick = { onSelect(pair) },
                    label = { Text(Coins.shortName(pair)) }
                )
            }
        }

        // CHANGED: this Box now fills all the remaining space (weight 1f). It measures its own size,
        // so the chart always gets the exact free area above the navigation bar.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onSizeChanged {
                    chartWidthPx = it.width.coerceAtLeast(1)
                    chartHeightPx = it.height.coerceAtLeast(1)
                }
        ) {
            val bmp = chart
            if (bmp != null) {
                // CHANGED: fillMaxSize instead of aspectRatio(1000f / 700f).
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Chart for ${Coins.shortName(selected)}",
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(candles?.size) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val total = candles?.size ?: return@detectTransformGestures
                                // Pinch: zoom > 1 means fingers moved apart, so show fewer candles.
                                val newCount = (visibleCount / zoom).coerceIn(10f, total.toFloat())
                                // Drag: moving right shows older candles.
                                val candlesPerPx = newCount / chartWidthPx.toFloat()
                                val newOffset = (endOffset + pan.x * candlesPerPx)
                                    .coerceIn(0f, (total - newCount).coerceAtLeast(0f))
                                visibleCount = newCount
                                endOffset = newOffset
                            }
                        }
                )
            } else if (error == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Loading chart...")
                }
            }

            // CHANGED: error messages now sit on top of the chart area instead of pushing it.
            Column(modifier = Modifier.align(Alignment.BottomStart)) {
                error?.let {
                    Text(
                        text = it,
                        modifier = Modifier.padding(16.dp)
                    )
                }

                for (msg in indicatorErrors) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

// ======================= NEWS =======================
// Reads news.json from GitHub and shows cards.

private val BullishGreen = Color(0xFF26A69A)
private val BearishRed = Color(0xFFEF5350)
private val NeutralGrey = Color(0xFF9E9E9E)

// News older than this many days is hidden in the app too
private const val KEEP_DAYS = 10

private fun directionColor(direction: String): Color {
    return when (direction.lowercase()) {
        "bullish" -> BullishGreen
        "bearish" -> BearishRed
        else -> NeutralGrey
    }
}

// Example: "BEARISH (92%) (2 days)". The duration part is left out if it is empty.
private fun headline(item: NewsItem): String {
    val base = "${item.direction.uppercase()} (${item.confidence}%)"
    return if (item.duration.isNotBlank()) "$base (${item.duration})" else base
}

// NEW: shows when the news was PUBLISHED (not when the notification arrived).
// item.published is Unix seconds. Example output: "07 Dec 2026, 8:05 PM"
private fun publishedText(item: NewsItem): String {
    if (item.published <= 0L) return ""
    val formatter = SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault())
    return formatter.format(Date(item.published * 1000L))
}

@Composable
fun NewsScreen(
    pendingNewsId: String? = null,
    onPendingHandled: () -> Unit = {}
) {
    var items by remember { mutableStateOf<List<NewsItem>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var openItem by remember { mutableStateOf<NewsItem?>(null) }

    // Loads once, then refreshes every 5 minutes while the News tab is open
    LaunchedEffect(Unit) {
        while (true) {
            try {
                val data = withContext(Dispatchers.IO) { NewsRepository.fetch() }
                val cutoff = System.currentTimeMillis() / 1000 - KEEP_DAYS * 86400L
                items = data.filter { it.published >= cutoff }
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Could not load news: ${e.message}"
            }
            loaded = true
            delay(5 * 60 * 1000L)
        }
    }

    // When a notification ID is waiting and the news list is loaded, open that card.
    // If the news is not in the list yet, it waits for the next refresh.
    LaunchedEffect(pendingNewsId, items) {
        if (pendingNewsId != null && items.isNotEmpty()) {
            val match = items.firstOrNull { it.id == pendingNewsId }
            if (match != null) {
                openItem = match
                onPendingHandled()
            }
        }
    }

    if (items.isNotEmpty()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { MoodSummary(items) }
            items(items) { item ->
                NewsCard(item = item, onClick = { openItem = item })
            }
        }
    } else {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when {
                    !loaded -> "Loading news..."
                    error != null -> error ?: ""
                    else -> "No news yet"
                },
                modifier = Modifier.padding(16.dp)
            )
        }
    }

    openItem?.let { item ->
        NewsDetailDialog(item = item, onDismiss = { openItem = null })
    }
}

// Top card: weighted market mood from all news in the list.
// Each news counts by its confidence, so a 92% item matters more than a 55% one.
@Composable
fun MoodSummary(items: List<NewsItem>) {
    val bullish = NewsRepository.bullishPercent(items) ?: return
    val bearish = 100 - bullish
    val color = when {
        bullish >= 55 -> BullishGreen
        bullish <= 45 -> BearishRed
        else -> NeutralGrey
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Market mood ($KEEP_DAYS days, ${items.size} news)",
                style = MaterialTheme.typography.labelLarge
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Bullish $bullish% | Bearish $bearish%",
                color = color,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun NewsCard(item: NewsItem, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = headline(item),
                color = directionColor(item.direction),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            // NEW: published date and time
            val dateText = publishedText(item)
            if (dateText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Published: $dateText",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.summary.replace("\n", " "),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun NewsDetailDialog(item: NewsItem, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = headline(item),
                color = directionColor(item.direction),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // NEW: published date and time
                val dateText = publishedText(item)
                if (dateText.isNotEmpty()) {
                    Text(
                        text = "Published: $dateText",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Text(text = item.title, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = item.summary)
                Spacer(modifier = Modifier.height(12.dp))
                Text(text = "Why it matters", fontWeight = FontWeight.Bold)
                Text(text = item.why)
                if (item.duration.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = "Effect likely lasts", fontWeight = FontWeight.Bold)
                    Text(text = item.duration)
                }
                if (item.coins.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = "Likely affected coins", fontWeight = FontWeight.Bold)
                    Text(text = item.coins.joinToString(", "))
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(text = "Source: ${item.source}")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (item.link.isNotBlank()) {
                    try {
                        uriHandler.openUri(item.link)
                    } catch (e: Exception) {
                        // ignore if no browser can open the link
                    }
                }
            }) { Text("Open source") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

// ======================= Indicators list =======================

@Composable
fun IndicatorsScreen(
    vm: IndicatorsViewModel,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit
) {
    val rows by vm.rows.collectAsState()
    val symbol by vm.symbol.collectAsState()
    var renameTarget by remember { mutableStateOf<IndicatorEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<IndicatorEntity?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "Indicators for ${Coins.shortName(symbol.ifEmpty { Coins.list.last() })}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(16.dp)
            )
            if (rows.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No indicators yet. Tap + to add one.")
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(rows, key = { it.indicator.id }) { row ->
                        IndicatorRowItem(
                            row = row,
                            onToggle = { vm.setEnabled(row.indicator.id, it) },
                            onEdit = { onEdit(row.indicator.id) },
                            onRename = { renameTarget = row.indicator },
                            onDuplicate = { vm.duplicate(row.indicator.id) },
                            onDelete = { deleteTarget = row.indicator }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onAdd,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Text("+", style = MaterialTheme.typography.headlineMedium)
        }
    }

    renameTarget?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename indicator") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.rename(target.id, newName)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete indicator?") },
            text = { Text("\"${target.name}\" will be removed from all coins and widgets.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(target.id)
                    deleteTarget = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IndicatorRowItem(
    row: IndicatorRow,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onEdit,
                    onLongClick = { menuOpen = true }
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = row.indicator.name,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = row.enabled, onCheckedChange = onToggle)
        }

        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
            DropdownMenuItem(text = { Text("Edit") }, onClick = { menuOpen = false; onEdit() })
            DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menuOpen = false; onDuplicate() })
            DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; onDelete() })
        }
    }
}

// ======================= Add / Edit screen =======================

@Composable
fun IndicatorEditorScreen(
    vm: IndicatorsViewModel,
    onClose: () -> Unit
) {
    val state by vm.editor.collectAsState()
    val error by vm.editorError.collectAsState()
    var showDiscard by remember { mutableStateOf(false) }

    fun tryClose() {
        if (state.hasUnsavedChanges) showDiscard = true else {
            vm.clearEditor()
            onClose()
        }
    }

    BackHandler { tryClose() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = if (state.id == null) "Add indicator" else "Edit indicator",
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = state.name,
            onValueChange = vm::onNameChange,
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = state.code,
            onValueChange = vm::onCodeChange,
            label = { Text("JavaScript code (paste here)") },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                vm.save { saved ->
                    if (saved) {
                        vm.clearEditor()
                        onClose()
                    }
                }
            }) { Text("Save") }
            TextButton(onClick = { tryClose() }) { Text("Cancel") }
        }
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Unsaved changes") },
            text = { Text("Leave without saving?") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscard = false
                    vm.clearEditor()
                    onClose()
                }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) { Text("Keep editing") }
            }
        )
    }
}