package com.vidly.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.vidly.app.data.manager.DownloadManager
import com.vidly.app.ui.download.DownloadQueueInline
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vidly.app.R
import com.vidly.app.data.repository.DownloadRepository
import com.vidly.app.data.repository.DownloadResult
import com.vidly.app.ui.history.HistoryScreen
import com.vidly.app.data.repository.HistoryRepository
import com.vidly.app.service.DownloadService
import com.vidly.app.settings.AppLocale
import com.vidly.app.settings.AppSettings
import com.vidly.app.settings.ThemeMode
import com.vidly.app.ui.settings.SettingsDrawer
import com.vidly.app.ui.theme.VidlyTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingUrl: String? = null

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Log.d(TAG, "izin notifikasi: $granted")
        }

    private val requestLegacyMediaPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Log.d(TAG, "izin membaca media lama: $granted")
        }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase, AppSettings.language(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        askNotificationPermission()

        val shareUrl = intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }

        if (shareUrl != null) {
            // Auto-download di background, langsung close activity
            val serviceIntent = Intent(this, DownloadService::class.java).apply {
                putExtra(DownloadService.EXTRA_URL, shareUrl)
            }
            startService(serviceIntent)
            finish()
            return
        }

        requestLegacyMediaPermissionIfNeeded()

        // Normal flow: buka UI
        pendingUrl = resolveUrl(savedInstanceState ?: Bundle())
        val settings = getSharedPreferences(AppSettings.PREFERENCES, MODE_PRIVATE)
        val initialTheme = AppSettings.themeMode(this)
        val initialLanguage = AppSettings.language(this)
        setContent {
            var themeMode by rememberSaveable { mutableStateOf(initialTheme) }
            var language by rememberSaveable { mutableStateOf(initialLanguage) }
            val localizedContext = remember(language) { AppLocale.wrap(this@MainActivity, language) }
            CompositionLocalProvider(LocalContext provides localizedContext) {
                VidlyTheme(themeMode = themeMode) {
                    VidlyHome(
                        shareUrl = pendingUrl,
                        downloadRepository = DownloadRepository(),
                        historyRepository = HistoryRepository(applicationContext),
                        appContext = applicationContext,
                        themeMode = themeMode,
                        language = language,
                        onThemeModeChanged = { selected ->
                            themeMode = selected
                            settings.edit().putString(AppSettings.KEY_THEME, selected.preferenceValue).apply()
                        },
                        onLanguageChanged = { selected ->
                            language = selected
                            settings.edit().putString(AppSettings.KEY_LANGUAGE, selected).apply()
                            recreate()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    /** URL dari intent share, lalu dari SharedPreferences yang diisi ShareReceiver. */
    private fun resolveUrl(savedInstanceState: Bundle): String? {
        val fromIntent = intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val fromPrefs = getSharedPreferences(ShareReceiverPrefs, MODE_PRIVATE)
            .let { prefs ->
                prefs.getString("url", null)?.also {
                    prefs.edit().remove("url").apply() // konsumsi sekali pakai
                }
            }

        val extras = intent?.getStringExtra(EXTRA_URL)?.trim()?.takeIf { it.isNotEmpty() }

        val resolved = fromIntent ?: extras ?: fromPrefs ?: savedInstanceState.getString(EXTRA_URL)
        Log.d(TAG, "URL terpilih: ${resolved?.take(80)}")
        return resolved
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun requestLegacyMediaPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestLegacyMediaPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingUrl?.let { outState.putString(EXTRA_URL, it) }
    }

    companion object {
        const val TAG = "VidlyMain"
        const val EXTRA_URL = "share_url"
        const val ShareReceiverPrefs = "vidly_shared_url"
    }
}

@Composable
fun VidlyHome(
    shareUrl: String? = null,
    downloadRepository: DownloadRepository,
    historyRepository: HistoryRepository,
    appContext: android.content.Context,
    themeMode: ThemeMode,
    language: String,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onLanguageChanged: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf(shareUrl ?: "") }
    var loading by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    val downloadManager = remember { DownloadManager.getInstance() }

    if (showHistory) {
        HistoryScreen(
            historyRepository = historyRepository,
            downloadRepository = downloadRepository,
            onBack = { showHistory = false }
        )
        return
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = Color.Black.copy(alpha = 0.38f),
        drawerContent = {
            SettingsDrawer(
                themeMode = themeMode,
                language = language,
                onThemeModeChanged = onThemeModeChanged,
                onLanguageChanged = onLanguageChanged,
                onClose = { scope.launch { drawerState.close() } }
            )
        }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            floatingActionButton = {
                FloatingActionButton(onClick = { scope.launch { drawerState.open() } }) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.settings)
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(R.drawable.vidly_logo_transparent),
                                contentDescription = stringResource(R.string.logo_description),
                                modifier = Modifier.size(48.dp),
                                contentScale = ContentScale.Fit
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(text = "Vidly", style = MaterialTheme.typography.headlineMedium)
                        }
                        Button(
                            onClick = { showHistory = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary
                            )
                        ) {
                            Text(stringResource(R.string.history))
                        }
                    }
                    Text(text = stringResource(R.string.home_description))

                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.url_label)) },
                        singleLine = true
                    )

                    Button(
                        onClick = {
                            if (url.isBlank()) {
                                return@Button
                            }
                            scope.launch {
                                loading = true
                                when (downloadRepository.downloadVideo(appContext, url.trim())) {
                                    is DownloadResult.Success -> {}
                                    is DownloadResult.Failure -> {}
                                }
                                loading = false
                            }
                        },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (loading) CircularProgressIndicator() else Text(stringResource(R.string.download))
                    }

                    DownloadQueueInline(
                        downloadManager = downloadManager,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Visual hint on the left edge for the swipe-open settings drawer.
                // Intentionally not clickable so the edge-swipe gesture passes through.
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight(0.2f)
                        .width(8.dp)
                        .background(
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp)
                        ),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    repeat(3) { index ->
                        Box(
                            modifier = Modifier
                                .size(width = 4.dp, height = 3.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(2.dp)
                                )
                        )
                        if (index < 2) Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}
