package com.veyra.browser

import android.os.Bundle
import android.provider.Settings
import android.os.Build
import android.app.role.RoleManager
import kotlinx.coroutines.delay
import androidx.compose.ui.window.Dialog
import android.content.Intent
import android.widget.Toast
import android.content.Context
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.MimeTypeMap
import android.webkit.CookieManager
import android.os.Environment
import android.net.Uri
import android.app.DownloadManager
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

private var Night by mutableStateOf(Color(0xFF202124))
private var Panel by mutableStateOf(Color(0xFF303134))
private var Cyan by mutableStateOf(Color(0xFF8AB4F8))
private var Muted by mutableStateOf(Color(0xFFBDC1C6))

private enum class BrowserScreen {
    HOME, BROWSER, TABS, BOOKMARKS, HISTORY, SETTINGS
}

private class BrowserTab(
    val id: Int,
    val webView: WebView,
    val incognito: Boolean = false,
    title: String = "تب جدید",
    url: String = ""
) {
    var title by mutableStateOf(title)
    var url by mutableStateOf(url)
    var loading by mutableStateOf(false)
    var progress by mutableStateOf(0)
    var barsVisible by mutableStateOf(true)
}

class MainActivity : ComponentActivity() {
    private var incomingUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launchUrl = intent?.dataString
        incomingUrl = launchUrl
        if (!launchUrl.isNullOrBlank()) {
            setIntent(Intent(intent).apply { data = null })
        }
        setContent {
            VeyraApp(
                incomingUrl = incomingUrl,
                onIncomingUrlHandled = { incomingUrl = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = intent.dataString
        setIntent(Intent(intent).apply { data = null })
        incomingUrl = url
    }
}

@Composable
fun VeyraApp(
    incomingUrl: String? = null,
    onIncomingUrlHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val themePrefs = remember {
        context.getSharedPreferences("veyra_settings", android.content.Context.MODE_PRIVATE)
    }
    var themeMode by remember {
        mutableStateOf(themePrefs.getString("theme_mode", "system") ?: "system")
    }
    val systemDark = isSystemInDarkTheme()
    val useDark = themeMode == "dark" || (themeMode == "system" && systemDark)

    val pageBackground = if (useDark) Color(0xFF202124) else Color(0xFFF8F9FA)
    val panelBackground = if (useDark) Color(0xFF303134) else Color(0xFFFFFFFF)
    val accentColor = if (useDark) Color(0xFF8AB4F8) else Color(0xFF1A73E8)
    val mutedColor = if (useDark) Color(0xFFBDC1C6) else Color(0xFF5F6368)

    if (Night != pageBackground) Night = pageBackground
    if (Panel != panelBackground) Panel = panelBackground
    if (Cyan != accentColor) Cyan = accentColor
    if (Muted != mutedColor) Muted = mutedColor

    val tabs = remember { mutableStateListOf<BrowserTab>() }
    var activeId by remember { mutableIntStateOf(-1) }
    var nextId by remember { mutableIntStateOf(1) }

    var address by remember { mutableStateOf("") }
    var screen by remember { mutableStateOf(BrowserScreen.HOME) }
    var javaScriptEnabled by remember { mutableStateOf(themePrefs.getBoolean("javascript_enabled", true)) }
    var desktopMode by remember { mutableStateOf(themePrefs.getBoolean("desktop_mode", false)) }
    var refresh by remember { mutableIntStateOf(0) }

    val activeTab = tabs.firstOrNull { it.id == activeId }

    fun createTab(url: String? = null, incognito: Boolean = false) {
        if (tabs.size >= 10) {
            screen = BrowserScreen.TABS
            return
        }

        val id = nextId++
        lateinit var tab: BrowserTab

        val web = WebView(context).apply {
            settings.javaScriptEnabled = javaScriptEnabled
            if (desktopMode) {
                settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            }
            settings.domStorageEnabled = !incognito
            if (incognito) {
                settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                settings.saveFormData = false
            }
            settings.loadsImagesAutomatically = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.setSupportMultipleWindows(true)
            settings.javaScriptCanOpenWindowsAutomatically = false
            webChromeClient = object : WebChromeClient() {
                override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?): Boolean {
                    if (!isUserGesture || tabs.size >= 10) return false
                    val message = resultMsg ?: return false
                    val transport = message.obj as? WebView.WebViewTransport ?: return false
                    createTab()
                    val popupTab = tabs.lastOrNull() ?: return false
                    transport.webView = popupTab.webView
                    message.sendToTarget()
                    return true
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    tab.title = title?.takeIf { it.isNotBlank() } ?: "بدون عنوان"
                }

                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    tab.progress = newProgress
                    if (newProgress >= 100) tab.loading = false
                }
            }
            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                try {
                    val fileName = resolveDownloadFileName(
                        url,
                        contentDisposition,
                        mimeType
                    )

                    val request = DownloadManager.Request(Uri.parse(url)).apply {
                        setTitle(fileName)
                        setDescription("در حال دانلود توسط VEYRA")
                        setMimeType(mimeType)
                        setNotificationVisibility(
                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                        )
                        setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS,
                            fileName
                        )
                        setAllowedOverMetered(true)
                        setAllowedOverRoaming(true)

                        if (!userAgent.isNullOrBlank()) {
                            addRequestHeader("User-Agent", userAgent)
                        }

                        val cookie = CookieManager.getInstance().getCookie(url)
                        if (!cookie.isNullOrBlank()) {
                            addRequestHeader("Cookie", cookie)
                        }
                    }

                    val manager = context.getSystemService(
                        Context.DOWNLOAD_SERVICE
                    ) as DownloadManager

                    val downloadId = manager.enqueue(request)

                    val prefs = context.getSharedPreferences(
                        "veyra_downloads",
                        Context.MODE_PRIVATE
                    )
                    val saved = prefs.getStringSet("download_ids", emptySet())
                        ?.toMutableSet() ?: mutableSetOf()

                    saved.add(downloadId.toString())
                    prefs.edit().putStringSet("download_ids", saved).apply()

                    Toast.makeText(
                        context,
                        "دانلود شروع شد: $fileName",
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        context,
                        "شروع دانلود ناموفق بود",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return false
                    if (scheme == "http" || scheme == "https") return false
                    if (scheme !in setOf("mailto", "tel", "sms", "smsto", "geo", "intent")) return false
                    return try {
                        val externalIntent = if (scheme == "intent") {
                            Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                        } else {
                            Intent(Intent.ACTION_VIEW, uri)
                        }
                        context.startActivity(externalIntent)
                        true
                    } catch (e: Exception) {
                        Toast.makeText(context, "برنامه‌ای برای بازکردن این لینک پیدا نشد", Toast.LENGTH_SHORT).show()
                        true
                    }
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    tab.loading = true
                    tab.progress = 0
                    tab.url = url.orEmpty()
                    if (tab.id == activeId) address = tab.url
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    tab.loading = false
                    tab.progress = 100
                    tab.url = url.orEmpty()
                    if (tab.id == activeId) address = tab.url
                    tab.title = view?.title?.takeIf { it.isNotBlank() } ?: tab.url
                    tab.barsVisible = false
                    if (!tab.incognito && tab.url.isNotBlank()) {
                        BrowserStorage.addHistory(
                            context,
                            BrowserEntry(tab.title, tab.url)
                        )
                    }
                    refresh++
                }
            }
        }

        tab = BrowserTab(id, web, incognito)
        web.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
            if (kotlin.math.abs(scrollY - oldScrollY) > 5) {
                tab.barsVisible = scrollY <= oldScrollY || scrollY < 16
            }
        }
        tabs.add(tab)
        activeId = id
        address = ""
        screen = BrowserScreen.BROWSER

        if (!url.isNullOrBlank()) {
            web.loadUrl(url)
        }
    }

    LaunchedEffect(incomingUrl) {
        val externalUrl = incomingUrl?.trim()
        if (!externalUrl.isNullOrBlank()) {
            val scheme = Uri.parse(externalUrl).scheme
            if (scheme.equals("http", true) || scheme.equals("https", true)) {
                createTab(externalUrl)
            }
            onIncomingUrlHandled()
        }
    }

    fun openAddress(input: String) {
        val value = input.trim()
        if (value.isBlank()) return

        val target = when {
            value.startsWith("https://", true) ||
                value.startsWith("http://", true) -> value
            value.contains(".") && !value.contains(" ") -> "https://$value"
            else -> "https://www.google.com/search?q=" +
                URLEncoder.encode(value, "UTF-8")
        }

        val tab = activeTab
        if (tab == null) {
            createTab(target)
        } else {
            tab.webView.loadUrl(target)
            screen = BrowserScreen.BROWSER
        }

        address = target
        keyboard?.hide()
    }

    fun closeTab(tab: BrowserTab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return

        val wasActive = tab.id == activeId
        (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
        tab.webView.stopLoading()
        if (tab.incognito) {
            tab.webView.clearHistory()
            tab.webView.clearFormData()
        }
        tab.webView.destroy()
        tabs.remove(tab)

        if (wasActive) {
            val next = tabs.getOrNull((index - 1).coerceAtLeast(0))
            if (next != null) {
                activeId = next.id
                address = next.url
                screen = if (next.url.isBlank()) BrowserScreen.HOME else BrowserScreen.BROWSER
            } else {
                activeId = -1
                address = ""
                screen = BrowserScreen.HOME
            }
        }
    }

    fun selectTab(tab: BrowserTab) {
        activeId = tab.id
        address = tab.url
        screen = if (tab.url.isBlank()) BrowserScreen.HOME else BrowserScreen.BROWSER
    }

    fun toggleBookmark() {
        val tab = activeTab ?: return
        if (tab.incognito || tab.url.isBlank()) return

        if (BrowserStorage.isBookmarked(context, tab.url)) {
            BrowserStorage.removeBookmark(context, tab.url)
        } else {
            BrowserStorage.addBookmark(
                context,
                BrowserEntry(tab.title, tab.url)
            )
        }
        refresh++
    }

    BackHandler(enabled = screen != BrowserScreen.HOME) {
        when (screen) {
            BrowserScreen.BROWSER -> {
                val tab = activeTab
                if (tab != null && tab.webView.canGoBack()) {
                    tab.webView.goBack()
                } else {
                    screen = BrowserScreen.HOME
                }
            }
            BrowserScreen.TABS,
            BrowserScreen.BOOKMARKS,
            BrowserScreen.HISTORY,
            BrowserScreen.SETTINGS -> screen = BrowserScreen.HOME
            else -> screen = BrowserScreen.HOME
        }
    }

    MaterialTheme(
        colorScheme = if (useDark) {
            darkColorScheme(
                primary = Cyan,
                background = Night,
                surface = Panel,
                onBackground = Color.White,
                onSurface = Color.White
            )
        } else {
            lightColorScheme(
                primary = Cyan,
                background = Night,
                surface = Panel,
                onBackground = Color(0xFF20242A),
                onSurface = Color(0xFF20242A)
            )
        }
    ) {
        if (screen == BrowserScreen.BROWSER && activeTab != null) {
            BrowserFullscreenContent(
                tab = activeTab,
                address = address,
                onAddressChange = { address = it },
                onOpen = { openAddress(it) },
                onTabs = { screen = BrowserScreen.TABS },
                onHome = { screen = BrowserScreen.HOME },
                onBookmark = { toggleBookmark() },
                onBack = { if (activeTab.webView.canGoBack()) activeTab.webView.goBack() },
                onForward = { if (activeTab.webView.canGoForward()) activeTab.webView.goForward() },
                onRefresh = { activeTab.webView.reload() },
                tabsCount = tabs.size
            )
        } else {
        Column(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(if (useDark) Color(0xFF303134) else Color(0xFFE8EAED), Night, Night)
                    )
                )
                .imePadding()
        ) {
            if (screen != BrowserScreen.HOME) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "VEYRA",
                        color = Cyan,
                        fontSize = 27.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp
                    )
                    Text(
                        activeTab?.title ?: "EXPLORE WITHOUT LIMITS",
                        color = Muted,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = Panel,
                    modifier = Modifier
                        .size(45.dp)
                        .clickable {
                            screen = BrowserScreen.TABS
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "${tabs.size}",
                            color = Cyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchSuggestionsField(
                    value = address,
                    onValueChange = { address = it },
                    onSearch = { openAddress(it) },
                    modifier = Modifier.weight(1f),
                    placeholder = "جست‌وجو یا واردکردن آدرس",
                    suggestionsEnabled = false
                )
                Spacer(Modifier.width(7.dp))
                Button(
                    onClick = { openAddress(address) },
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 16.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("برو")
                }
            }

            }

            when (screen) {
                BrowserScreen.BROWSER -> {
                    if (activeTab != null) {
                        key(activeTab.id) {
                            AndroidView(
                                factory = {
                                    (activeTab.webView.parent as? ViewGroup)
                                        ?.removeView(activeTab.webView)
                                    activeTab.webView
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(top = 8.dp)
                            )
                        }
                    } else {
                        HomeContent(
                            onOpen = { openAddress(it) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                BrowserScreen.HOME -> {
                    HomeContent(
                        onOpen = { openAddress(it) },
                        modifier = Modifier.weight(1f)
                    )
                }

                BrowserScreen.TABS -> {
                    Column(Modifier.weight(1f).padding(18.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("تب‌های باز", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                            Text("${tabs.size} / 10", color = Cyan)
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { createTab() },
                                enabled = tabs.size < 10,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("＋ تب جدید")
                            }
                            OutlinedButton(
                                onClick = { createTab(incognito = true) },
                                enabled = tabs.size < 10,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("◉ تب ناشناس")
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(bottom = 20.dp)
                        ) {
                            items(tabs, key = { it.id }) { tab ->
                                val isActive = tab.id == activeId
                                Surface(
                                    color = if (tab.incognito) {
                                        Color(0xFF252331)
                                    } else {
                                        Panel.copy(alpha = 0.88f)
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    border = BorderStroke(
                                        if (isActive) 2.dp else 1.dp,
                                        if (isActive) Cyan else Color.White.copy(alpha = 0.16f)
                                    ),
                                    shadowElevation = if (isActive) 8.dp else 3.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectTab(tab) }
                                ) {
                                    Column(Modifier.padding(17.dp)) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                Text(
                                                    if (tab.incognito) "◉" else "▣",
                                                    color = if (tab.incognito) {
                                                        Color(0xFFC5B4FF)
                                                    } else {
                                                        Cyan
                                                    },
                                                    fontSize = 17.sp
                                                )
                                                Text(
                                                    if (tab.incognito) "تب ناشناس" else "تب عادی",
                                                    color = if (tab.incognito) {
                                                        Color(0xFFC5B4FF)
                                                    } else {
                                                        Cyan
                                                    },
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                if (isActive) {
                                                    Surface(
                                                        color = Cyan.copy(alpha = 0.16f),
                                                        shape = RoundedCornerShape(20.dp)
                                                    ) {
                                                        Text(
                                                            "فعال",
                                                            color = Cyan,
                                                            fontSize = 10.sp,
                                                            modifier = Modifier.padding(
                                                                horizontal = 9.dp,
                                                                vertical = 4.dp
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                            TextButton(onClick = { closeTab(tab) }) {
                                                Text(
                                                    "× بستن",
                                                    color = Color(0xFFFF8585),
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }

                                        Spacer(Modifier.height(13.dp))
                                        Text(
                                            tab.title,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            tab.url.ifBlank { "صفحه جدید؛ هنوز سایتی باز نشده" },
                                            color = Muted,
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .background(
                                                    if (isActive) Cyan else Color.White.copy(alpha = 0.10f),
                                                    RoundedCornerShape(10.dp)
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                BrowserScreen.BOOKMARKS -> {
                    val entries = remember(refresh) {
                        BrowserStorage.getBookmarks(context)
                    }
                    Column(Modifier.weight(1f).padding(18.dp)) {
                        Text("نشانک‌ها", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        if (entries.isEmpty()) {
                            EmptyMessage("هنوز نشانکی ذخیره نکردی")
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                items(entries, key = { it.url }) { entry ->
                                    EntryCard(
                                        entry = entry,
                                        onOpen = {
                                            address = entry.url
                                            if (activeTab == null) createTab(entry.url)
                                            else {
                                                activeTab.webView.loadUrl(entry.url)
                                                screen = BrowserScreen.BROWSER
                                            }
                                        },
                                        onDelete = {
                                            BrowserStorage.removeBookmark(context, entry.url)
                                            refresh++
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                BrowserScreen.HISTORY -> {
                    val entries = remember(refresh) {
                        BrowserStorage.getHistory(context)
                    }
                    Column(Modifier.weight(1f).padding(18.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("تاریخچه", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            TextButton(onClick = {
                                BrowserStorage.clearHistory(context)
                                refresh++
                            }) {
                                Text("پاک‌کردن", color = Color(0xFFFF8888))
                            }
                        }
                        if (entries.isEmpty()) {
                            EmptyMessage("تاریخچه‌ای وجود ندارد")
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                items(entries, key = { it.url }) { entry ->
                                    EntryCard(
                                        entry = entry,
                                        onOpen = {
                                            address = entry.url
                                            if (activeTab == null) createTab(entry.url)
                                            else {
                                                activeTab.webView.loadUrl(entry.url)
                                                screen = BrowserScreen.BROWSER
                                            }
                                        },
                                        onDelete = {
                                            // تاریخچه با پاک‌کردن کامل حذف می‌شود.
                                        },
                                        showDelete = false
                                    )
                                }
                            }
                        }
                    }
                }

                BrowserScreen.SETTINGS -> {
                    Column(
                        Modifier
                            .weight(1f)
                            .verticalScroll(androidx.compose.foundation.rememberScrollState())
                            .padding(18.dp)
                    ) {
                        Text("تنظیمات", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(16.dp))

                        Text("ظاهر برنامه", color = Cyan, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            listOf(
                                "light" to "روشن",
                                "dark" to "تاریک",
                                "system" to "خودکار"
                            ).forEach { (mode, title) ->
                                Surface(
                                    color = if (themeMode == mode) Cyan.copy(alpha = 0.18f) else Panel,
                                    shape = RoundedCornerShape(13.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (themeMode == mode) Cyan else Muted.copy(alpha = 0.25f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            themeMode = mode
                                            themePrefs.edit().putString("theme_mode", mode).apply()
                                        }
                                ) {
                                    Box(
                                        Modifier.padding(vertical = 13.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            title,
                                            color = if (themeMode == mode) Cyan
                                                    else MaterialTheme.colorScheme.onSurface,
                                            fontWeight = if (themeMode == mode) FontWeight.Bold
                                                         else FontWeight.Normal,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        SettingSwitch(
                            title = "فعال بودن JavaScript",
                            description = "برای عملکرد سایت‌های مدرن",
                            checked = javaScriptEnabled,
                            onChange = {
                                javaScriptEnabled = it
                                themePrefs.edit().putBoolean("javascript_enabled", it).apply()
                                tabs.forEach { tab ->
                                    tab.webView.settings.javaScriptEnabled = it
                                }
                            }
                        )
                        Spacer(Modifier.height(10.dp))
                        SettingSwitch(
                            title = "نمایش دسکتاپ",
                            description = "درخواست نسخه رایانه‌ای سایت‌ها",
                            checked = desktopMode,
                            onChange = {
                                desktopMode = it
                                themePrefs.edit().putBoolean("desktop_mode", it).apply()
                                tabs.forEach { tab ->
                                    tab.webView.settings.userAgentString =
                                        if (it) {
                                            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                                        } else {
                                            android.webkit.WebSettings.getDefaultUserAgent(context)
                                        }
                                    tab.webView.reload()
                                }
                            }
                        )
                        Spacer(Modifier.height(18.dp))
                        Surface(
                            color = Color.White.copy(alpha = 0.09f),
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            val roleManager = context.getSystemService(RoleManager::class.java)
                                            if (roleManager != null &&
                                                roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER)
                                            ) {
                                                if (roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                                                    Toast.makeText(context, "VEYRA مرورگر پیش‌فرض است", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    context.startActivity(
                                                        roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
                                                    )
                                                }
                                            } else {
                                                context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                                            }
                                        } else {
                                            context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                                        }
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "باز کردن تنظیمات برنامه‌های پیش‌فرض ممکن نشد", Toast.LENGTH_LONG).show()
                                    }
                                }
                        ) {
                            Row(
                                Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "مرورگر پیش‌فرض",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "تنظیم VEYRA به‌عنوان مرورگر اصلی دستگاه",
                                        color = Muted,
                                        fontSize = 11.sp
                                    )
                                }
                                Text("◉", color = Cyan, fontSize = 25.sp)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Surface(
                            color = Panel,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text("درباره VEYRA", color = Cyan, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                Text("نسخه 0.2.0", color = MaterialTheme.colorScheme.onSurface)
                                Text("مرورگر شخصی VEYRA", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (screen == BrowserScreen.BROWSER) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Panel)
                        .padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrowserButton("back", "بازگشت", activeTab?.webView?.canGoBack() == true) {
                        activeTab?.webView?.goBack()
                    }
                    BrowserButton("forward", "جلو", activeTab?.webView?.canGoForward() == true) {
                        activeTab?.webView?.goForward()
                    }
                    BrowserButton("refresh", "تازه‌سازی") {
                        activeTab?.webView?.reload()
                    }
                    BrowserButton(
                        if (activeTab != null &&
                            BrowserStorage.isBookmarked(context, activeTab.url)
                        ) "bookmark" else "bookmark",
                        "نشانک"
                    ) {
                        toggleBookmark()
                    }
                    BrowserButton("plus", "تب جدید", tabs.size < 10) {
                        createTab()
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Night.copy(alpha = 0.18f)
                            )
                        )
                    )
                    .padding(horizontal = 5.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavItem("خانه", "home", screen == BrowserScreen.HOME) {
                    screen = BrowserScreen.HOME
                }
                NavItem("نشانک", "bookmark", screen == BrowserScreen.BOOKMARKS) {
                    screen = BrowserScreen.BOOKMARKS
                    refresh++
                }
                NavItem("تاریخچه", "history", screen == BrowserScreen.HISTORY) {
                    screen = BrowserScreen.HISTORY
                    refresh++
                }
                NavItem("تب‌ها", "tabs", screen == BrowserScreen.TABS) {
                    screen = BrowserScreen.TABS
                }
                NavItem("تنظیمات", "settings", screen == BrowserScreen.SETTINGS) {
                    screen = BrowserScreen.SETTINGS
                }
            }
        }
        }
    }
}

@Composable
private fun BrowserFullscreenContent(
    tab: BrowserTab,
    address: String,
    onAddressChange: (String) -> Unit,
    onOpen: (String) -> Unit,
    onTabs: () -> Unit,
    onHome: () -> Unit,
    onBookmark: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onRefresh: () -> Unit,
    tabsCount: Int
) {
    var showDownloads by remember(tab.id) { mutableStateOf(false) }
    var showTranslationMenu by remember(tab.id) { mutableStateOf(false) }
    var translated by remember(tab.id) { mutableStateOf(false) }
    var translating by remember(tab.id) { mutableStateOf(false) }
    var translationMessage by remember(tab.id) { mutableStateOf("") }
    var translationLanguage by remember(tab.id) { mutableStateOf("fa") }

    LaunchedEffect(translating) {
        if (translating) {
            var finished = false
            repeat(300) {
                val status = readTranslationStatus(tab.webView)
                when (status) {
                    "success" -> {
                        translated = true
                        translating = false
                        translationMessage = "ترجمه انجام شد"
                        finished = true
                    }
                    "error" -> {
                        translated = false
                        translating = false
                        translationMessage = "ترجمه ناموفق بود؛ اتصال اینترنت را بررسی کن"
                        finished = true
                    }
                }
                if (finished) return@LaunchedEffect
                delay(400)
            }
            if (!finished) {
                translating = false
                translationMessage = "زمان ترجمه بیش از حد طول کشید"
            }
        }
    }

    LaunchedEffect(tab.url) {
        translated = false
        translating = false
        translationMessage = ""
        showTranslationMenu = false
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Night)
    ) {
        key(tab.id) {
            AndroidView(
                factory = {
                    (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
                    tab.webView
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (tab.barsVisible) {
            Surface(
                color = Color(0xA8E5F1F8),
                shape = RoundedCornerShape(36.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.68f)),
                shadowElevation = 18.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 13.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SearchSuggestionsField(
                        value = address,
                        onValueChange = onAddressChange,
                        onSearch = onOpen,
                        modifier = Modifier.weight(1f),
                        placeholder = "جست‌وجو یا آدرس سایت",
                        glass = true,
                        fontSize = 13,
                        suggestionsEnabled = false
                    )
                    TextButton(onClick = onTabs) {
                        Text("$tabsCount", color = Color(0xFF252A30), fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { showDownloads = true }) {
                        Text("⬇", color = Color(0xFF1A73E8), fontSize = 19.sp)
                    }
                    Box {
                        TextButton(
                            onClick = { showTranslationMenu = true },
                            enabled = !translating
                        ) {
                            Text(
                                if (translating) "در حال ترجمه..."
                                else if (translated) "متن اصلی" else "ترجمه",
                                color = Color(0xFF1A73E8),
                                fontSize = 12.sp
                            )
                        }

                        DropdownMenu(
                            expanded = showTranslationMenu,
                            onDismissRequest = { showTranslationMenu = false }
                        ) {
                            val languages = listOf(
                                "fa" to "فارسی",
                                "en" to "انگلیسی",
                                "de" to "آلمانی",
                                "fr" to "فرانسوی",
                                "es" to "اسپانیایی",
                                "ar" to "عربی",
                                "tr" to "ترکی",
                                "it" to "ایتالیایی",
                                "ru" to "روسی",
                                "zh-CN" to "چینی"
                            )

                            if (translated) {
                                DropdownMenuItem(
                                    text = { Text("بازگشت به متن اصلی") },
                                    onClick = {
                                        showTranslationMenu = false
                                        restoreOriginalPage(tab.webView)
                                        translated = false
                                        translationMessage = "متن اصلی بازیابی شد"
                                    }
                                )
                            }

                            languages.forEach { (code, name) ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = {
                                        showTranslationMenu = false
                                        translationLanguage = code
                                        translated = false
                                        translationMessage = "در حال ترجمه..."
                                        translating = true
                                        translatePage(tab.webView, code)
                                    }
                                )
                            }
                        }
                    }
                }
                if (translationMessage.isNotBlank()) {
                    Text(
                        translationMessage,
                        color = Color(0xFF1A73E8),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 16.dp, bottom = 5.dp)
                    )
                }
                if (tab.loading) {
                    LinearProgressIndicator(
                        progress = tab.progress / 100f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .height(2.dp),
                        color = Cyan,
                        trackColor = Color.Transparent
                    )
                }
                }
            }

            Surface(
                color = Color(0xA8E5F1F8),
                shape = RoundedCornerShape(38.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.68f)),
                shadowElevation = 18.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 17.dp)
            ) {
                Row(
                    Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrowserButton("back", "بازگشت", tab.webView.canGoBack(), onBack)
                    BrowserButton("forward", "جلو", tab.webView.canGoForward(), onForward)
                    BrowserButton("refresh", "تازه‌سازی", onClick = onRefresh)
                    BrowserButton("bookmark", "نشانک", onClick = onBookmark)
                    BrowserButton("plus", "تب‌ها", onClick = onTabs)
                    TextButton(onClick = onHome) {
                        Text("خانه", color = Color(0xFF30363D), fontSize = 11.sp)
                    }
                }
            }
        } else {
            Surface(
                color = Color(0xA8E5F1F8),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.68f)),
                shadowElevation = 14.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 5.dp)
                    .clickable { tab.barsVisible = true }
            ) {
                Text(
                    "⌄ نمایش نوارها",
                    color = Color(0xFF30363D),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp)
                )
            }
        }

        if (showDownloads) {
            DownloadManagerDialog(
                onDismiss = { showDownloads = false }
            )
        }
    }
}




private fun resolveDownloadFileName(
    url: String,
    contentDisposition: String?,
    mimeType: String?
): String {
    val guessed = URLUtil.guessFileName(
        url,
        contentDisposition,
        mimeType
    )

    val currentExtension = guessed.substringAfterLast(
        ".",
        ""
    ).lowercase()

    val urlExtension = try {
        Uri.parse(url).lastPathSegment
            ?.substringAfterLast(".", "")
            ?.lowercase()
            ?.takeIf { it.matches(Regex("[a-z0-9]{2,5}")) }
    } catch (_: Exception) {
        null
    }

    val mime = mimeType?.substringBefore(";")?.trim()?.lowercase()

    val mimeExtension = when (mime) {
        "audio/mpeg" -> "mp3"
        "audio/mp4" -> "m4a"
        "audio/aac" -> "aac"
        "audio/ogg" -> "ogg"
        "audio/wav", "audio/x-wav" -> "wav"
        "audio/flac" -> "flac"
        "audio/webm" -> "webm"
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        "video/3gpp" -> "3gp"
        "application/pdf" -> "pdf"
        else -> mime?.let {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(it)
        }
    }

    val extension = when {
        currentExtension.isNotBlank() && currentExtension != "bin" -> currentExtension
        !urlExtension.isNullOrBlank() -> urlExtension
        !mimeExtension.isNullOrBlank() -> mimeExtension
        else -> ""
    }.take(10)

    val rawBaseName = if (
        currentExtension.isNotBlank() && currentExtension != "bin"
    ) {
        guessed.substringBeforeLast(".", guessed)
    } else {
        guessed.removeSuffix(".bin")
    }

    val safeBaseName = rawBaseName
        .replace("/", "_")
        .replace("\\", "_")
        .replace(":", "_")
        .replace("*", "_")
        .replace("?", "_")
        .replace('"', '_')
        .replace("<", "_")
        .replace(">", "_")
        .replace("|", "_")
        .replace(Regex("[\\p{Cntrl}]"), "_")
        .trim()
        .trim('.')
        .take(120)
        .ifBlank { "download" }

    return if (extension.isBlank()) {
        safeBaseName
    } else {
        "$safeBaseName.$extension"
    }
}

private fun translatePage(webView: WebView, language: String) {
    val target = org.json.JSONObject.quote(language)

    val script = """
        (function() {
            try {
                window.__veyraTranslationStatus = 'pending';

                if (window.__veyraRestore) window.__veyraRestore();

                const walker = document.createTreeWalker(
                    document.body,
                    NodeFilter.SHOW_TEXT
                );

                const nodes = [];
                let node;

                while ((node = walker.nextNode()) && nodes.length < 70) {
                    const parent = node.parentElement;
                    if (!parent) continue;

                    const tag = parent.tagName;
                    if (['SCRIPT','STYLE','NOSCRIPT','TEXTAREA','INPUT','CODE','PRE'].includes(tag)) continue;
                    if (parent.closest('[contenteditable="true"]')) continue;

                    const value = node.nodeValue.trim();
                    if (value.length < 2 || value.length > 500) continue;

                    nodes.push(node);
                }

                if (nodes.length === 0) {
                    window.__veyraTranslationStatus = 'error';
                    return;
                }

                window.__veyraOriginal = nodes.map(n => [n, n.nodeValue]);

                window.__veyraRestore = function() {
                    (window.__veyraOriginal || []).forEach(item => {
                        if (item[0].isConnected) item[0].nodeValue = item[1];
                    });
                };

                const originals = window.__veyraOriginal;
                const target = $target;
                let index = 0;
                let completed = 0;
                let failed = 0;

                const translateOne = async function(item) {
                    try {
                        const url =
                            'https://translate.googleapis.com/translate_a/single' +
                            '?client=gtx&sl=auto&tl=' + encodeURIComponent(target) +
                            '&dt=t&q=' + encodeURIComponent(item[1].trim());

                        const response = await fetch(url);
                        if (!response.ok) throw new Error('HTTP ' + response.status);

                        const data = await response.json();
                        if (!data || !data[0]) throw new Error('Invalid response');

                        const result = data[0].map(part => part[0] || '').join('');
                        if (!result) throw new Error('Empty translation');

                        if (item[0].isConnected) {
                            item[0].nodeValue = result;
                            completed++;
                        }
                    } catch (e) {
                        failed++;
                    }
                };

                const worker = async function() {
                    while (index < originals.length) {
                        const current = originals[index++];
                        await translateOne(current);
                    }
                };

                Promise.all([
                    worker(), worker(), worker(), worker()
                ]).then(() => {
                    window.__veyraTranslationStatus =
                        completed > 0 ? 'success' : 'error';
                    window.__veyraTranslationCompleted = completed;
                    window.__veyraTranslationFailed = failed;
                }).catch(() => {
                    window.__veyraTranslationStatus =
                        completed > 0 ? 'success' : 'error';
                });

            } catch (e) {
                window.__veyraTranslationStatus = 'error';
            }
        })();
    """.trimIndent()

    webView.evaluateJavascript(script, null)
}

private suspend fun readTranslationStatus(webView: WebView): String =
    suspendCancellableCoroutine { continuation ->
        webView.evaluateJavascript(
            "window.__veyraTranslationStatus || 'pending'"
        ) { result ->
            if (continuation.isActive) {
                continuation.resume(result?.trim('"') ?: "error")
            }
        }
    }

private fun restoreOriginalPage(webView: WebView) {
    webView.evaluateJavascript(
        "if (window.__veyraRestore) window.__veyraRestore();",
        null
    )
}

private data class VeyraDownload(
    val id: Long,
    val name: String,
    val downloaded: Long,
    val total: Long,
    val status: Int
) {
    val percent: Int
        get() = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else 0
}

private fun formatDownloadSize(bytes: Long): String {
    if (bytes < 0) return "نامشخص"
    if (bytes < 1024) return "$bytes B"
    if (bytes < 1024 * 1024) return "%.1f KB".format(bytes / 1024.0)
    if (bytes < 1024L * 1024L * 1024L) return "%.1f MB".format(bytes / (1024.0 * 1024.0))
    return "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}

@Composable
private fun DownloadManagerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var downloads by remember { mutableStateOf<List<VeyraDownload>>(emptyList()) }

    LaunchedEffect(Unit) {
        while (true) {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val prefs = context.getSharedPreferences("veyra_downloads", Context.MODE_PRIVATE)
            val ids = prefs.getStringSet("download_ids", emptySet())
                ?.mapNotNull { it.toLongOrNull() }
                ?: emptyList()

            val result = mutableListOf<VeyraDownload>()

            if (ids.isNotEmpty()) {
                val cursor = manager.query(
                    DownloadManager.Query().setFilterById(*ids.toLongArray())
                )
                cursor?.use {
                    while (it.moveToNext()) {
                        val id = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))
                        val title = it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE))
                            ?: "فایل بدون نام"
                        val downloaded = it.getLong(
                            it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                        )
                        val total = it.getLong(
                            it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                        )
                        val status = it.getInt(
                            it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                        )
                        result.add(VeyraDownload(id, title, downloaded, total, status))
                    }
                }
            }

            downloads = result.sortedByDescending { it.id }
            delay(900)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = Panel,
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
            shadowElevation = 20.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "مدیریت دانلودها",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onDismiss) {
                        Text("بستن", color = Cyan)
                    }
                }

                if (downloads.isEmpty()) {
                    Text(
                        "هنوز دانلودی ثبت نشده است.",
                        color = Muted,
                        modifier = Modifier.padding(vertical = 28.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 440.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(downloads, key = { it.id }) { item ->
                            val statusText = when (item.status) {
                                DownloadManager.STATUS_PENDING -> "در صف دانلود"
                                DownloadManager.STATUS_RUNNING -> "در حال دانلود"
                                DownloadManager.STATUS_PAUSED -> "متوقف شده"
                                DownloadManager.STATUS_SUCCESSFUL -> "تکمیل شد"
                                DownloadManager.STATUS_FAILED -> "ناموفق"
                                else -> "در حال بررسی"
                            }

                            Surface(
                                color = Night.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(17.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(13.dp)) {
                                    Text(
                                        item.name,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2
                                    )
                                    Spacer(Modifier.height(7.dp))
                                    Text(
                                        "$statusText  •  ${if (item.total > 0) "${item.percent}%" else "درصد نامشخص"}",
                                        color = Cyan,
                                        fontSize = 12.sp
                                    )
                                    LinearProgressIndicator(
                                        progress = item.percent / 100f,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 7.dp)
                                            .height(3.dp),
                                        color = Cyan,
                                        trackColor = Muted.copy(alpha = 0.2f)
                                    )
                                    Text(
                                        "${formatDownloadSize(item.downloaded)} / ${if (item.total > 0) formatDownloadSize(item.total) else "حجم کل نامشخص"}",
                                        color = Muted,
                                        fontSize = 11.sp
                                    )

                                    if (item.status == DownloadManager.STATUS_SUCCESSFUL) {
                                        TextButton(
                                            onClick = {
                                                try {
                                                    val manager = context.getSystemService(
                                                        Context.DOWNLOAD_SERVICE
                                                    ) as DownloadManager
                                                    val uri = manager.getUriForDownloadedFile(item.id)
                                                    if (uri != null) {
                                                        val mime = manager.getMimeTypeForDownloadedFile(item.id)
                                                            ?: "*/*"
                                                        val intent = Intent(Intent.ACTION_VIEW)
                                                            .setDataAndType(uri, mime)
                                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                        context.startActivity(intent)
                                                    } else {
                                                        Toast.makeText(
                                                            context,
                                                            "فایل پیدا نشد",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                } catch (e: Exception) {
                                                    Toast.makeText(
                                                        context,
                                                        "برنامه‌ای برای بازکردن این فایل پیدا نشد",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        ) {
                                            Text("بازکردن فایل", color = Cyan)
                                        }
                                    }

                                    if (item.status == DownloadManager.STATUS_SUCCESSFUL) {
                                        TextButton(
                                            onClick = {
                                                val prefs = context.getSharedPreferences(
                                                    "veyra_downloads",
                                                    Context.MODE_PRIVATE
                                                )
                                                val saved = prefs.getStringSet(
                                                    "download_ids",
                                                    emptySet()
                                                )?.toMutableSet() ?: mutableSetOf()
                                                saved.remove(item.id.toString())
                                                prefs.edit().putStringSet("download_ids", saved).apply()
                                            }
                                        ) {
                                            Text("حذف از فهرست", color = Muted)
                                        }
                                    }

                                    if (
                                        item.status == DownloadManager.STATUS_PENDING ||
                                        item.status == DownloadManager.STATUS_RUNNING ||
                                        item.status == DownloadManager.STATUS_PAUSED
                                    ) {
                                        TextButton(
                                            onClick = {
                                                val manager = context.getSystemService(
                                                    Context.DOWNLOAD_SERVICE
                                                ) as DownloadManager
                                                manager.remove(item.id)

                                                val prefs = context.getSharedPreferences(
                                                    "veyra_downloads",
                                                    Context.MODE_PRIVATE
                                                )
                                                val saved = prefs.getStringSet(
                                                    "download_ids",
                                                    emptySet()
                                                )?.toMutableSet() ?: mutableSetOf()
                                                saved.remove(item.id.toString())
                                                prefs.edit().putStringSet("download_ids", saved).apply()
                                            }
                                        ) {
                                            Text("لغو دانلود", color = Color(0xFFE53935))
                                        }
                                    }

                                    if (item.status == DownloadManager.STATUS_FAILED) {
                                        TextButton(
                                            onClick = {
                                                val manager = context.getSystemService(
                                                    Context.DOWNLOAD_SERVICE
                                                ) as DownloadManager
                                                manager.remove(item.id)
                                                val prefs = context.getSharedPreferences(
                                                    "veyra_downloads",
                                                    Context.MODE_PRIVATE
                                                )
                                                val saved = prefs.getStringSet(
                                                    "download_ids",
                                                    emptySet()
                                                )?.toMutableSet() ?: mutableSetOf()
                                                saved.remove(item.id.toString())
                                                prefs.edit().putStringSet("download_ids", saved).apply()
                                            }
                                        ) {
                                            Text("حذف از فهرست", color = Muted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun SearchSuggestionsField(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String,
    glass: Boolean = false,
    fontSize: Int = 14,
    trailingSearchButton: Boolean = false,
    suggestionsEnabled: Boolean = true
) {
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(value, suggestionsEnabled) {
        suggestions = emptyList()
        if (!suggestionsEnabled) return@LaunchedEffect
        expanded = false

        val query = value.trim()
        if (query.length < 2) return@LaunchedEffect

        delay(350)

        val results = withContext(Dispatchers.IO) {
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val connection = java.net.URL(
                    "https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded"
                ).openConnection() as java.net.HttpURLConnection

                connection.connectTimeout = 4000
                connection.readTimeout = 4000
                connection.setRequestProperty("User-Agent", "VEYRA Browser")

                try {
                    val response = connection.inputStream.bufferedReader().use {
                        it.readText()
                    }
                    val json = org.json.JSONArray(response)
                    val list = json.getJSONArray(1)
                    (0 until list.length())
                        .map { list.getString(it) }
                        .distinct()
                        .take(7)
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        if (value.trim() == query) {
            suggestions = results
            expanded = results.isNotEmpty()
        }
    }

    Column(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(
                fontSize = fontSize.sp
            ),
            placeholder = {
                Text(
                    placeholder,
                    color = if (glass) Color(0xFF626A73) else Muted,
                    fontSize = (fontSize - 1).sp
                )
            },
            shape = RoundedCornerShape(if (glass) 22.dp else 20.dp),
            trailingIcon = if (trailingSearchButton) {
                {
                    TextButton(onClick = {
                        expanded = false
                        if (value.isNotBlank()) onSearch(value)
                    }) {
                        Text("⌕", color = Cyan, fontSize = 25.sp)
                    }
                }
            } else null,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = if (glass) Color.Transparent else Cyan,
                unfocusedBorderColor = if (glass) Color.Transparent else Muted.copy(alpha = 0.45f),
                focusedContainerColor = if (glass) Color.White.copy(alpha = 0.24f) else Panel,
                unfocusedContainerColor = if (glass) Color.White.copy(alpha = 0.17f) else Panel,
                focusedTextColor = if (glass) Color(0xFF20242A) else MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = if (glass) Color(0xFF20242A) else MaterialTheme.colorScheme.onSurface,
                cursorColor = if (glass) Color(0xFF30343A) else Cyan
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(
                onGo = {
                    expanded = false
                    if (value.isNotBlank()) onSearch(value)
                }
            )
        )

        if (suggestionsEnabled && expanded && suggestions.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp),
                shape = RoundedCornerShape(17.dp),
                color = if (glass) Color(0xFFF0F3F7) else Panel,
                shadowElevation = 10.dp,
                border = BorderStroke(
                    1.dp,
                    if (glass) Color.White else Muted.copy(alpha = 0.2f)
                )
            ) {
                Column(Modifier.padding(vertical = 5.dp)) {
                    suggestions.forEach { suggestion ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expanded = false
                                    onValueChange(suggestion)
                                    onSearch(suggestion)
                                }
                                .padding(horizontal = 13.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "⌕",
                                color = if (glass) Color(0xFF1A73E8) else Cyan,
                                fontSize = 19.sp
                            )
                            Spacer(Modifier.width(11.dp))
                            Text(
                                suggestion,
                                color = if (glass) Color(0xFF20242A)
                                    else MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeContent(
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(105.dp))

        Text(
            "VEYRA",
            color = Cyan,
            fontSize = 35.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 4.5.sp
        )

        Spacer(Modifier.height(30.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = Color.White.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.42f)),
            shadowElevation = 12.dp
        ) {
            SearchSuggestionsField(
                value = query,
                onValueChange = { query = it },
                onSearch = onOpen,
                modifier = Modifier.fillMaxWidth().padding(3.dp),
                placeholder = "جست‌وجو یا آدرس سایت",
                glass = true,
                trailingSearchButton = true
            )
        }

        Spacer(Modifier.height(32.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Shortcut("G", "Google", Modifier.weight(1f)) {
                onOpen("https://www.google.com")
            }
            Shortcut("Y", "YouTube", Modifier.weight(1f)) {
                onOpen("https://m.youtube.com")
            }
            Shortcut("W", "Wikipedia", Modifier.weight(1f)) {
                onOpen("https://www.wikipedia.org")
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun Shortcut(
    letter: String,
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.size(66.dp),
            shape = RoundedCornerShape(22.dp),
            color = Color.White.copy(alpha = 0.13f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.38f)),
            shadowElevation = 8.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    letter,
                    color = Cyan,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(title, color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun EntryCard(
    entry: BrowserEntry,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    showDelete: Boolean = true
) {
    Surface(color = Panel, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).clickable(onClick = onOpen)) {
                Text(entry.title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                Text(entry.url, color = Muted, fontSize = 11.sp, maxLines = 1)
            }
            if (showDelete) {
                TextButton(onClick = onDelete) {
                    Text("حذف", color = Color(0xFFFF8888))
                }
            }
        }
    }
}

@Composable
private fun EmptyMessage(message: String) {
    Box(Modifier.fillMaxWidth().padding(35.dp), contentAlignment = Alignment.Center) {
        Text(message, color = Muted)
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Text(description, color = Muted, fontSize = 11.sp)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun NavItem(
    title: String,
    symbol: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(66.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.size(if (selected) 52.dp else 48.dp),
            shape = CircleShape,
            color = if (selected) {
                Color(0xFFB8F5FA).copy(alpha = 0.24f)
            } else {
                Color.White.copy(alpha = 0.10f)
            },
            border = BorderStroke(
                1.dp,
                if (selected) Color.White.copy(alpha = 0.82f)
                else Color.White.copy(alpha = 0.35f)
            ),
            shadowElevation = if (selected) 12.dp else 5.dp
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.background(
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (selected) 0.24f else 0.13f),
                            Color.White.copy(alpha = 0.02f)
                        )
                    )
                )
            ) {
                VeyraGlyph(
                    name = symbol,
                    selected = selected,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            title,
            fontSize = 9.sp,
            color = if (selected) Cyan else Muted,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun VeyraGlyph(
    name: String,
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) Cyan else Muted

    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f

        fun point(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * sx, y * sy)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(tint, point(x1, y1), point(x2, y2), 1.8f * sx, cap = StrokeCap.Round)
        }
        fun circle(x: Float, y: Float, r: Float) {
            drawCircle(tint, r * sx, point(x, y), style = Stroke(1.8f * sx))
        }
        fun path(vararg coords: Float) {
            val p = androidx.compose.ui.graphics.Path()
            p.moveTo(coords[0] * sx, coords[1] * sy)
            var i = 2
            while (i < coords.size) {
                p.lineTo(coords[i] * sx, coords[i + 1] * sy)
                i += 2
            }
            drawPath(p, tint, style = Stroke(1.8f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        when (name) {
            "home" -> {
                path(3f, 10f, 12f, 3f, 21f, 10f)
                path(5f, 9f, 5f, 21f, 19f, 21f, 19f, 9f)
                path(10f, 21f, 10f, 14f, 14f, 14f, 14f, 21f)
            }
            "bookmark" -> {
                path(6f, 3f, 18f, 3f, 18f, 21f, 12f, 17f, 6f, 21f, 6f, 3f)
            }
            "history" -> {
                path(4f, 8f, 4f, 3f, 9f, 3f)
                path(4f, 8f, 8f, 8f)
                circle(12f, 12f, 8.5f)
                path(12f, 7f, 12f, 12f, 16f, 14f)
            }
            "tabs" -> {
                drawRoundRect(tint, point(3f, 6f), androidx.compose.ui.geometry.Size(15f * sx, 14f * sy), androidx.compose.ui.geometry.CornerRadius(2f * sx), style = Stroke(1.8f * sx))
                drawRoundRect(tint, point(7f, 3f), androidx.compose.ui.geometry.Size(14f * sx, 14f * sy), androidx.compose.ui.geometry.CornerRadius(2f * sx), style = Stroke(1.8f * sx))
            }
            "settings" -> {
                circle(12f, 12f, 8.5f)
                circle(12f, 12f, 3f)
                for (a in 0..7) {
                    val angle = a * Math.PI / 4.0
                    val x1 = 12f + (9f * kotlin.math.cos(angle)).toFloat()
                    val y1 = 12f + (9f * kotlin.math.sin(angle)).toFloat()
                    val x2 = 12f + (11f * kotlin.math.cos(angle)).toFloat()
                    val y2 = 12f + (11f * kotlin.math.sin(angle)).toFloat()
                    line(x1, y1, x2, y2)
                }
            }
            "back" -> path(19f, 12f, 5f, 12f, 12f, 5f, 5f, 12f, 12f, 19f)
            "forward" -> path(5f, 12f, 19f, 12f, 12f, 5f, 19f, 12f, 12f, 19f)
            "refresh" -> {
                path(20f, 7f, 20f, 3f, 16f, 3f)
                path(20f, 3f, 15f, 8f)
                path(19f, 11f, 19f, 12f, 18f, 17f, 14f, 20f, 8f, 19f, 4f, 15f, 4f, 9f, 7f, 5f, 11f, 4f)
            }
            "plus" -> {
                line(12f, 4f, 12f, 20f)
                line(4f, 12f, 20f, 12f)
            }
        }
    }
}

@Composable
private fun BrowserButton(
    symbol: String,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    TextButton(onClick = onClick, enabled = enabled) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            VeyraGlyph(
                name = symbol,
                selected = true,
                modifier = Modifier.size(23.dp)
            )
            Text(label, fontSize = 9.sp, color = Muted)
        }
    }
}
