package com.veyra.browser

import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            VeyraBrowser()
        }
    }
}

@Composable
fun VeyraBrowser() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var address by remember { mutableStateOf("https://example.com") }
    val keyboard = LocalSoftwareKeyboardController.current

    val browser = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            loadUrl("https://example.com")
        }
    }

    BackHandler(enabled = browser.canGoBack()) {
        browser.goBack()
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF00D9FF),
            background = Color(0xFF080D18),
            surface = Color(0xFF111827)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            Text(
                text = "VEYRA",
                color = Color(0xFF00D9FF),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(16.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Search or enter address") },
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Go
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            browser.loadUrl(
                                if (address.startsWith("http")) address
                                else "https://www.google.com/search?q=$address"
                            )
                            keyboard?.hide()
                        }
                    )
                )

                Button(
                    onClick = {
                        browser.loadUrl(
                            if (address.startsWith("http")) address
                            else "https://www.google.com/search?q=$address"
                        )
                        keyboard?.hide()
                    },
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Text("GO")
                }
            }

            AndroidView(
                factory = { browser },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TextButton(onClick = {
                    if (browser.canGoBack()) browser.goBack()
                }) {
                    Text("BACK")
                }

                TextButton(onClick = {
                    browser.loadUrl("https://example.com")
                    address = "https://example.com"
                }) {
                    Text("HOME")
                }

                TextButton(onClick = {
                    browser.reload()
                }) {
                    Text("RELOAD")
                }

                TextButton(onClick = {
                    if (browser.canGoForward()) browser.goForward()
                }) {
                    Text("FORWARD")
                }
            }
        }
    }
}
