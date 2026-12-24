package com.veyra.browser

import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URLEncoder

private val Night = Color(0xFF080D18)
private val Panel = Color(0xFF142238)
private val Cyan = Color(0xFF35E5F5)
private val Muted = Color(0xFF91A4BA)

private enum class BrowserScreen {
    HOME, BROWSER, TABS, BOOKMARKS, HISTORY, SETTINGS
}

private class BrowserTab(
    val id: Int,
    val webView: WebView,
    title: String = "تب جدید",
    url: String = ""
) {
    var title by mutableStateOf(title)
    var url by mutableStateOf(url)
    var loading by mutableStateOf(false)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VeyraApp() }
    }
}

@Composable
fun VeyraApp() {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    val tabs = remember { mutableStateListOf<BrowserTab>() }
    var activeId by remember { mutableIntStateOf(-1) }
    var nextId by remember { mutableIntStateOf(1) }

    var address by remember { mutableStateOf("") }
    var screen by remember { mutableStateOf(BrowserScreen.HOME) }
    var javaScriptEnabled by remember { mutableStateOf(true) }
    var desktopMode by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }

    val activeTab = tabs.firstOrNull { it.id == activeId }

    fun createTab(url: String? = null) {
        if (tabs.size >= 10) {
            screen = BrowserScreen.TABS
            return
        }

        val id = nextId++
        lateinit var tab: BrowserTab

        val web = WebView(context).apply {
            settings.javaScriptEnabled = javaScriptEnabled
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView?, title: String?) {
                    tab.title = title?.takeIf { it.isNotBlank() } ?: "بدون عنوان"
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    tab.loading = true
                    tab.url = url.orEmpty()
                    address = tab.url
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    tab.loading = false
                    tab.url = url.orEmpty()
                    address = tab.url
                    tab.title = view?.title?.takeIf { it.isNotBlank() } ?: tab.url
                    if (tab.url.isNotBlank()) {
                        BrowserStorage.addHistory(
                            context,
                            BrowserEntry(tab.title, tab.url)
                        )
                    }
                    refresh++
                }
            }
        }

        tab = BrowserTab(id, web)
        tabs.add(tab)
        activeId = id
        address = ""
        screen = BrowserScreen.BROWSER

        if (!url.isNullOrBlank()) {
            web.loadUrl(url)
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
        if (tab.url.isBlank()) return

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

    BackHandler(enabled = screen != BrowserScreen.HOME || activeTab != null) {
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
        colorScheme = darkColorScheme(
            primary = Cyan,
            background = Night,
            surface = Panel,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF15243A), Night, Color(0xFF080D18))
                    )
                )
                .imePadding()
        ) {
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
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = {
                        Text("جست‌وجو یا واردکردن آدرس", color = Muted)
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Cyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = Cyan
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(
                        onGo = { openAddress(address) }
                    )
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
                        Button(
                            onClick = { createTab() },
                            enabled = tabs.size < 10,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("＋ تب جدید")
                        }
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            items(tabs, key = { it.id }) { tab ->
                                Surface(
                                    color = Panel,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        Modifier.padding(13.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            Modifier.weight(1f).clickable {
                                                selectTab(tab)
                                            }
                                        ) {
                                            Text(
                                                tab.title,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                            Text(
                                                tab.url.ifBlank { "صفحه جدید" },
                                                color = Muted,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                        }
                                        TextButton(onClick = { closeTab(tab) }) {
                                            Text("بستن", color = Color(0xFFFF7777))
                                        }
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
                        SettingSwitch(
                            title = "فعال بودن JavaScript",
                            description = "برای عملکرد سایت‌های مدرن",
                            checked = javaScriptEnabled,
                            onChange = {
                                javaScriptEnabled = it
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
                            color = Panel,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text("درباره VEYRA", color = Cyan, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                Text("نسخه 0.2.0", color = Color.White)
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
                    BrowserButton("‹", "بازگشت", activeTab?.webView?.canGoBack() == true) {
                        activeTab?.webView?.goBack()
                    }
                    BrowserButton("›", "جلو", activeTab?.webView?.canGoForward() == true) {
                        activeTab?.webView?.goForward()
                    }
                    BrowserButton("↻", "تازه‌سازی") {
                        activeTab?.webView?.reload()
                    }
                    BrowserButton(
                        if (activeTab != null &&
                            BrowserStorage.isBookmarked(context, activeTab.url)
                        ) "★" else "☆",
                        "نشانک"
                    ) {
                        toggleBookmark()
                    }
                    BrowserButton("+", "تب جدید", tabs.size < 10) {
                        createTab()
                    }
                }
            }

            NavigationBar(
                containerColor = Color(0xFF101B2B),
                contentColor = Cyan
            ) {
                NavItem("خانه", "⌂", screen == BrowserScreen.HOME) {
                    screen = BrowserScreen.HOME
                }
                NavItem("نشانک", "★", screen == BrowserScreen.BOOKMARKS) {
                    screen = BrowserScreen.BOOKMARKS
                    refresh++
                }
                NavItem("تاریخچه", "◷", screen == BrowserScreen.HISTORY) {
                    screen = BrowserScreen.HISTORY
                    refresh++
                }
                NavItem("تب‌ها", "▣", screen == BrowserScreen.TABS) {
                    screen = BrowserScreen.TABS
                }
                NavItem("تنظیمات", "⚙", screen == BrowserScreen.SETTINGS) {
                    screen = BrowserScreen.SETTINGS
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
    Column(
        modifier
            .verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(20.dp)
    ) {
        Spacer(Modifier.height(25.dp))
        Text(
            "دنیای وب،\nبا امضای VEYRA",
            color = Color.White,
            fontSize = 30.sp,
            lineHeight = 39.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        Text("سریع جست‌وجو کن و مسیر خودت رو پیدا کن.", color = Muted)
        Spacer(Modifier.height(25.dp))
        Surface(
            color = Color(0xFF173047),
            shape = RoundedCornerShape(23.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("YOUR WEB. YOUR WAY.", color = Cyan, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    "آماده‌ای چیزی رو کشف کنی؟",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text("یک آدرس وارد کن یا از میانبرها شروع کن.", color = Muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(25.dp))
        Text("دسترسی سریع", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Shortcut("G", "Google", Modifier.weight(1f)) {
                onOpen("https://www.google.com")
            }
            Shortcut("W", "Wikipedia", Modifier.weight(1f)) {
                onOpen("https://www.wikipedia.org")
            }
            Shortcut("Y", "YouTube", Modifier.weight(1f)) {
                onOpen("https://m.youtube.com")
            }
        }
        Spacer(Modifier.height(25.dp))
        Text("VEYRA Browser", color = Cyan, fontSize = 13.sp)
        Text(
            "مرورگر شخصی تو؛ با تب‌های مستقل و ابزارهای کاربردی.",
            color = Muted,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(25.dp))
    }
}

@Composable
private fun Shortcut(
    letter: String,
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        color = Panel,
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            Modifier.padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(color = Color(0xFF18364A), shape = CircleShape, modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(letter, color = Cyan, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(title, color = Color.White, fontSize = 11.sp)
        }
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
                Text(entry.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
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
                Text(title, color = Color.White, fontWeight = FontWeight.Bold)
                Text(description, color = Muted, fontSize = 11.sp)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun RowScope.NavItem(
    title: String,
    symbol: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = {
            Text(
                symbol,
                color = if (selected) Cyan else Muted,
                fontSize = 19.sp
            )
        },
        label = {
            Text(title, fontSize = 9.sp, maxLines = 1)
        },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = Cyan,
            selectedTextColor = Cyan,
            unselectedIconColor = Muted,
            unselectedTextColor = Muted,
            indicatorColor = Color(0xFF20364A)
        )
    )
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
            Text(symbol, fontSize = 21.sp, color = Cyan)
            Text(label, fontSize = 9.sp, color = Muted)
        }
    }
}
