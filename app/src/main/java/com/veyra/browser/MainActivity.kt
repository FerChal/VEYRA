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

            NavigationBar(
                containerColor = Color(0xFF101B2B),
                contentColor = Cyan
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

@Composable
private fun HomeContent(
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF173B50)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("V", color = Cyan, fontSize = 29.sp, fontWeight = FontWeight.Black)
                }
            }
            Column {
                Text("VEYRA", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                Text("BROWSER EXPERIENCE", color = Muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
            }
        }

        Spacer(Modifier.height(34.dp))

        Text("فراتر از یک مرورگر.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(7.dp))
        Text(
            "دنیای خودت را\nکشف کن.",
            color = Color.White,
            fontSize = 34.sp,
            lineHeight = 43.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "با VEYRA، مسیر تازه‌ای در دنیای وب بساز.",
            color = Muted,
            fontSize = 13.sp
        )

        Spacer(Modifier.height(27.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF16445A), Color(0xFF17283F), Color(0xFF251E42))
                    ),
                    RoundedCornerShape(26.dp)
                )
                .padding(22.dp)
        ) {
            Column {
                Text("YOUR WEB. YOUR WAY.", color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
                Spacer(Modifier.height(15.dp))
                Text(
                    "آمادهٔ کشف چیزهای تازه‌ای؟",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    "جست‌وجو کن، بگرد و دنیای موردعلاقه‌ات را پیدا کن.",
                    color = Color(0xFFB4C7D9),
                    fontSize = 12.sp,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(17.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .background(Cyan, CircleShape)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("یک تجربهٔ متفاوت از وب", color = Cyan, fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(30.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("دسترسی سریع", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("SHORTCUTS", color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
        }

        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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

        Spacer(Modifier.height(27.dp))

        Surface(
            color = Color(0xFF101D2D),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(17.dp)) {
                Text("ساخته‌شده برای تو", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text(
                    "تب‌های مستقل، نشانک‌ها و تاریخچه؛ همه در یک فضای یکپارچه.",
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 18.sp
                )
            }
        }

        Spacer(Modifier.height(25.dp))
        Text("VEYRA  •  EXPLORE WITHOUT LIMITS", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(15.dp))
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
        color = Color(0xFF142238),
        shape = RoundedCornerShape(19.dp)
    ) {
        Column(
            Modifier.padding(vertical = 17.dp, horizontal = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .size(43.dp)
                    .background(Color(0xFF1B3B50), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(letter, color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.height(10.dp))
            Text(title, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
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
            VeyraGlyph(
                name = symbol,
                selected = selected,
                modifier = Modifier.size(23.dp)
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
