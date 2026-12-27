package com.asbyweb.smartcompanion

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Html
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                MainAppScaffold()
            }
        }
    }
}

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    data object News : Screen("news", "News", Icons.Default.Newspaper)
    data object Tools : Screen("tools", "Tools", Icons.Default.Build)
    data object Utilities : Screen("utilities", "Utilities", Icons.Default.GridView)
}

val bottomNavItems = listOf(Screen.News, Screen.Tools, Screen.Utilities)

data class BlogPost(
    val title: String,
    val date: String,
    val content: String,
    val url: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScaffold() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ASBY Smart Hub", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        bottomBar = {
            NavigationBar {
                bottomNavItems.forEach { screen ->
                    NavigationBarItem(
                        icon = { Icon(screen.icon, contentDescription = screen.title) },
                        label = { Text(screen.title) },
                        selected = currentRoute == screen.route,
                        onClick = {
                            navController.navigate(screen.route) {
                                popUpTo(navController.graph.startDestinationId) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.News.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.News.route) { NewsScreen() }
            composable(Screen.Tools.route) { ToolsScreen() }
            composable(Screen.Utilities.route) { UtilitiesScreen() }
        }
    }
}

suspend fun fetchBloggerPosts(feedUrl: String): List<BlogPost> = withContext(Dispatchers.IO) {
    val conn = (URL(feedUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10000
        readTimeout = 10000
        requestMethod = "GET"
    }
    try {
        val response = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(response)
        val feed = json.getJSONObject("feed")
        val entries = feed.optJSONArray("entry") ?: return@withContext emptyList()
        val list = mutableListOf<BlogPost>()

        for (i in 0 until entries.length()) {
            val item = entries.getJSONObject(i)
            val title = item.optJSONObject("title")?.optString("\$t", "Untitled") ?: "Untitled"
            val date = item.optJSONObject("published")?.optString("\$t", "")?.take(10) ?: ""
            val rawHtml = item.optJSONObject("content")?.optString("\$t", "")
                ?: item.optJSONObject("summary")?.optString("\$t", "")
                ?: ""
            val plainText = Html.fromHtml(rawHtml, Html.FROM_HTML_MODE_COMPACT).toString().trim()

            var postUrl = ""
            val links = item.optJSONArray("link")
            if (links != null) {
                for (j in 0 until links.length()) {
                    val linkObj = links.getJSONObject(j)
                    if (linkObj.optString("rel") == "alternate") {
                        postUrl = linkObj.optString("href")
                        break
                    }
                }
            }
            list.add(BlogPost(title, date, plainText, postUrl))
        }
        list
    } finally {
        conn.disconnect()
    }
}

@Composable
fun NewsScreen() {
    val sources = mapOf(
        "ASBY Web" to "https://asbyweb.blogspot.com/feeds/posts/default?alt=json&max-results=15",
        "Ads Dyka" to "https://adsdyka.blogspot.com/feeds/posts/default?alt=json&max-results=15"
    )
    var selectedSource by remember { mutableStateOf("ASBY Web") }
    var posts by remember { mutableStateOf<List<BlogPost>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var selectedPost by remember { mutableStateOf<BlogPost?>(null) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun loadPosts() {
        val url = sources[selectedSource] ?: return
        scope.launch {
            isLoading = true
            errorMsg = null
            try {
                posts = fetchBloggerPosts(url)
            } catch (e: Exception) {
                errorMsg = "ইন্টারনেট বা ফিড লোড করতে সমস্যা হয়েছে।"
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(selectedSource) {
        loadPosts()
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sources.keys.forEach { source ->
                    FilterChip(
                        selected = selectedSource == source,
                        onClick = { selectedSource = source },
                        label = { Text(source) }
                    )
                }
            }
            IconButton(onClick = { loadPosts() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh")
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            errorMsg != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(errorMsg ?: "")
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = { loadPosts() }) { Text("আবার চেষ্টা করুন") }
                    }
                }
            }
            posts.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("কোনো আর্টিকেল পাওয়া যায়নি।")
                }
            }
            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(posts) { post ->
                        ElevatedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedPost = post }
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    "$selectedSource • ${post.date}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    post.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    post.content,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedPost?.let { post ->
        AlertDialog(
            onDismissRequest = { selectedPost = null },
            title = { Text(post.title, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        post.content.ifEmpty { "বিস্তারিত পড়তে নিচের ব্রাউজার বাটনে ক্লিক করুন।" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                if (post.url.isNotEmpty()) {
                    TextButton(onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(post.url))
                        context.startActivity(intent)
                    }) {
                        Icon(Icons.Default.OpenInBrowser, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Browser-এ খুলুন")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedPost = null }) {
                    Text("বন্ধ করুন")
                }
            }
        )
    }
}

@Composable
fun ToolsScreen() {
    var text by remember { mutableStateOf("") }
    val words = if (text.isBlank()) 0 else text.trim().split(Regex("\\s+")).size
    val chars = text.length
    val charsNoSpace = text.count { !it.isWhitespace() }
    val lines = if (text.isEmpty()) 0 else text.lines().size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            "ওয়ার্ড ও ক্যারেক্টার কাউন্টার",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("এখানে বাংলা বা ইংরেজি লেখা লিখুন/পেস্ট করুন...") },
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("মোট শব্দ (Words): $words", style = MaterialTheme.typography.titleMedium)
                Text("মোট অক্ষর (Characters): $chars")
                Text("স্পেস ছাড়া অক্ষর: $charsNoSpace")
                Text("মোট লাইন (Lines): $lines")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = { text = "" },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("সব মুছুন (Clear)")
        }
    }
}

@Composable
fun UtilitiesScreen() {
    var num1 by remember { mutableStateOf("") }
    var num2 by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("ফলাফল এখানে দেখাবে") }

    fun calculate(op: String) {
        val a = num1.toDoubleOrNull()
        val b = num2.toDoubleOrNull()
        if (a == null || b == null) {
            result = "দয়া করে দুটি সঠিক সংখ্যা লিখুন"
            return
        }
        val res = when (op) {
            "+" -> a + b
            "-" -> a - b
            "×" -> a * b
            "÷" -> if (b == 0.0) {
                result = "০ দিয়ে ভাগ করা যায় না"
                return
            } else a / b
            "%" -> (a * b) / 100.0
            else -> 0.0
        }
        result = if (res % 1.0 == 0.0) {
            "উত্তর: ${res.toLong()}"
        } else {
            "উত্তর: ${String.format(Locale.US, "%.2f", res)}"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "সহজ ক্যালকুলেটর",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        OutlinedTextField(
            value = num1,
            onValueChange = { num1 = it },
            label = { Text("প্রথম সংখ্যা") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = num2,
            onValueChange = { num2 = it },
            label = { Text("দ্বিতীয় সংখ্যা (বা % হার)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("+", "-", "×", "÷", "%").forEach { op ->
                Button(
                    onClick = { calculate(op) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(op, style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Text(
                result,
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
