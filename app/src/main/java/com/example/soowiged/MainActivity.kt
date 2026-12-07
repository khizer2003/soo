package com.example.soowiged

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.soowiged.ui.theme.SoowigedTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    // NEW: the news ID from a tapped notification. Null when none.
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

    // NEW: called when the app is already open and a notification is tapped.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readNewsId(intent)
    }

    // NEW: reads the ID from a link like soowiged://news/ID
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
fun AppScreen(pendingNewsId: String? = null, onPendingHandled: () -> Unit = {}) {
    var tab by remember { mutableStateOf(0) }

    // NEW: when a notification ID arrives, jump to the News tab
    LaunchedEffect(pendingNewsId) {
        if (pendingNewsId != null) tab = 1
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Text("📈") },
                    label = { Text("Charts") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Text("📰") },
                    label = { Text("News") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            if (tab == 0) ChartsScreen()
            else NewsScreen(pendingNewsId = pendingNewsId, onPendingHandled = onPendingHandled)
        }
    }
}

// ---------------------------------------------------------------
// CHARTS: unchanged from your version (zoomable chart, 500 candles)
// ---------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartsScreen() {
    // BTC is the last coin in the list, so it opens first
    var selected by remember { mutableStateOf(Coins.list.last()) }
    var candles by remember { mutableStateOf<List<Candle>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    // Reloads whenever the selected coin changes, then refreshes every 30 seconds
    LaunchedEffect(selected) {
        candles = emptyList()
        error = null
        while (true) {
            try {
                val data = withContext(Dispatchers.IO) {
                    BinanceApi.getCandles(selected, 500)
                }
                candles = data
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Could not load data: ${e.message}"
            }
            delay(30_000)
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
                    onClick = { selected = pair },
                    label = { Text(Coins.shortName(pair)) }
                )
            }
        }

        if (candles.isNotEmpty()) {
            ZoomableChart(
                candles = candles,
                coinName = Coins.shortName(selected),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else if (error == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text("Loading chart...")
            }
        }

        error?.let {
            Text(
                text = it,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

// ---------------------------------------------------------------
// NEWS: reads news.json from GitHub and shows cards
// ---------------------------------------------------------------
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

@Composable
fun NewsScreen(pendingNewsId: String? = null, onPendingHandled: () -> Unit = {}) {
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

    // NEW: when a notification ID is waiting and the news list is loaded,
    // open that card. If the news is not in the list yet, it waits for the next refresh.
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
            }) {
                Text("Open source")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}