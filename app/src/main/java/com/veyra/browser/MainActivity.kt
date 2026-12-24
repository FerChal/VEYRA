package com.veyra.browser

import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URLEncoder

private val Night = Color(0xFF070B16)
private val Panel = Color(0xFF111B2B)
private val Cyan = Color(0xFF35E5F5)
private val GlassBorder = Color.White.copy(alpha = 0.13f)
private val Muted = Color(0xFF91A4BA)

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
    var address by remember { mutableStateOf("") }
    var isBrowsing by remember { mutableStateOf(false) }
    var pageTitle by remember { mutableStateOf("صفحه اصلی") }

    val browser = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    address = url.orEmpty()
                    pageTitle = view?.title?.takeIf { it.isNotBlank() } ?: "VEYRA"
                }
            }
        }
    }

    fun openAddress(input: String) {
        val value = input.trim()
        if (value.isEmpty()) return
        val target = when {
            value.startsWith("https://", true) || value.startsWith("http://", true) -> value
            value.contains(".") && !value.contains(" ") -> "https://$value"
            else -> "https://www.google.com/search?q=" + URLEncoder.encode(value, "UTF-8")
        }
        address = target
        isBrowsing = true
        browser.loadUrl(target)
        keyboard?.hide()
    }

    BackHandler(enabled = isBrowsing) {
        if (browser.canGoBack()) browser.goBack()
        else {
            isBrowsing = false
            address = ""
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
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF101A2B), Night, Color(0xFF080D19))))
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        "VEYRA",
                        color = Cyan,
                        fontSize = 29.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp
                    )
                    Text(
                        if (isBrowsing) pageTitle else "EXPLORE WITHOUT LIMITS",
                        color = Muted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        maxLines = 1
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = Panel,
                    modifier = Modifier.size(52.dp).shadow(12.dp, CircleShape).border(1.dp, GlassBorder, CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("V", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("جست‌وجو یا واردکردن آدرس", color = Muted) },
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Cyan.copy(alpha = 0.8f),
                        unfocusedBorderColor = GlassBorder,
                        focusedContainerColor = Color.White.copy(alpha = 0.075f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.045f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = Cyan
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { openAddress(address) })
                )
                Spacer(Modifier.width(9.dp))
                Button(
                    onClick = { openAddress(address) },
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 17.dp)
                ) {
                    Text("برو", fontWeight = FontWeight.Bold)
                }
            }

            if (isBrowsing) {
                AndroidView(
                    factory = { browser },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = 12.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(listOf(Color(0xFF24384C), Color(0xFF111B2B))))
                        .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrowserAction("‹", "بازگشت", browser.canGoBack()) { browser.goBack() }
                    BrowserAction("›", "جلو", browser.canGoForward()) { browser.goForward() }
                    BrowserAction("↻", "بارگذاری") { browser.reload() }
                    BrowserAction("⌂", "خانه") {
                        isBrowsing = false
                        address = ""
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                ) {
                    Spacer(Modifier.height(28.dp))
                    Text(
                        "دنیای وب،\nبا امضای VEYRA",
                        color = Color.White,
                        fontSize = 30.sp,
                        lineHeight = 39.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "سریع جست‌وجو کن و مسیر خودت رو پیدا کن.",
                        color = Muted,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(26.dp))
                    Surface(
                        color = Color(0xFF173047),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth().shadow(16.dp, RoundedCornerShape(24.dp)).border(1.dp, GlassBorder, RoundedCornerShape(24.dp))
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Text(
                                "YOUR WEB. YOUR WAY.",
                                color = Cyan,
                                fontSize = 11.sp,
                                letterSpacing = 1.5.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "آماده‌ای چیزی رو کشف کنی؟",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                "یک آدرس وارد کن یا از میانبرها شروع کن.",
                                color = Muted,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    Text(
                        "دسترسی سریع",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Shortcut("G", "Google", Modifier.weight(1f)) {
                            openAddress("https://www.google.com")
                        }
                        Shortcut("W", "Wikipedia", Modifier.weight(1f)) {
                            openAddress("https://www.wikipedia.org")
                        }
                        Shortcut("Y", "YouTube", Modifier.weight(1f)) {
                            openAddress("https://m.youtube.com")
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                    Text(
                        "درباره VEYRA",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "این شروع راهه. امکاناتی مثل تب‌ها، نشانک‌ها و مدیریت دانلود در نسخه‌های بعدی اضافه می‌شن.",
                        color = Muted,
                        fontSize = 13.sp,
                        lineHeight = 21.sp
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }

            if (!isBrowsing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(listOf(Color(0xFF24384C), Color(0xFF111B2B))))
                        .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                        .padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Text("خانه", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("نشانک‌ها", color = Muted, fontSize = 12.sp)
                    Text("تاریخچه", color = Muted, fontSize = 12.sp)
                    Text("تنظیمات", color = Muted, fontSize = 12.sp)
                }
            }
        }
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
        modifier = modifier.clickable(onClick = onClick).shadow(12.dp, RoundedCornerShape(23.dp)).border(1.dp, GlassBorder, RoundedCornerShape(23.dp)),
        color = Color(0xFF15263B),
        shape = RoundedCornerShape(23.dp)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF18364A),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(letter, color = Cyan, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun BrowserAction(
    symbol: String,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    TextButton(onClick = onClick, enabled = enabled) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(symbol, fontSize = 22.sp, color = Cyan)
            Text(label, fontSize = 10.sp, color = Muted)
        }
    }
}
