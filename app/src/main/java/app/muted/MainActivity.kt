package app.muted

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Proof of concept: one slider, one reset button, raw engine diagnostics on screen. */
class MainActivity : ComponentActivity() {
    private lateinit var engine: ShizukuColorEngine

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    @OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Draw edge-to-edge on every API level and let the system pick bar icon contrast
        // from the current light/dark mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        engine = ShizukuColorEngine(applicationContext)
        val prefs = getSharedPreferences("muted", MODE_PRIVATE)
        setContent {
            MutedTheme {
                var onboarded by remember { mutableStateOf(prefs.getBoolean("onboarded", false)) }
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var percent by rememberSaveable { mutableStateOf(100f) }
                var log by remember { mutableStateOf("") }
                val scope = rememberCoroutineScope()

                // System back from Settings returns to the main screen instead of exiting.
                BackHandler(enabled = showSettings) { showSettings = false }

                // Each change spawns a shell process, so throttle while dragging.
                LaunchedEffect(engine) {
                    snapshotFlow { percent.roundToInt() }.drop(1).sample(100).collect { p ->
                        log = engine.setSaturation(p).fold(
                            onSuccess = { getString(R.string.result_ok, p, engine.lastMethod) },
                            onFailure = { getString(R.string.result_failed, it.message ?: it.toString()) },
                        )
                    }
                }

                val reset: () -> Unit = {
                    percent = 100f
                    scope.launch {
                        log = engine.reset().fold(
                            onSuccess = { getString(R.string.result_ok, 100, engine.lastMethod) },
                            onFailure = { getString(R.string.result_failed, it.message ?: it.toString()) },
                        )
                    }
                }

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    stringResource(
                                        if (showSettings) R.string.settings_title else R.string.header_title,
                                    ),
                                )
                            },
                            navigationIcon = {
                                if (showSettings) {
                                    IconButton(onClick = { showSettings = false }) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = stringResource(R.string.cd_back),
                                        )
                                    }
                                }
                            },
                            actions = {
                                if (!showSettings && onboarded) {
                                    IconButton(onClick = { showSettings = true }) {
                                        Icon(
                                            Icons.Filled.Settings,
                                            contentDescription = stringResource(R.string.cd_settings),
                                        )
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                            ),
                        )
                    },
                    // Keep the edge-to-edge background out of the status bar,
                    // navigation bar and display cutout.
                    contentWindowInsets = WindowInsets.safeDrawing,
                ) { innerPadding ->
                    Box(Modifier.fillMaxSize().padding(innerPadding)) {
                        when {
                            showSettings -> SettingsScreen(
                                engine = engine,
                                log = log,
                                onRestartOnboarding = {
                                    prefs.edit().putBoolean("onboarded", false).apply()
                                    showSettings = false
                                    onboarded = false
                                },
                            )
                            !onboarded -> OnboardingScreen(engine) {
                                prefs.edit().putBoolean("onboarded", true).apply()
                                onboarded = true
                            }
                            else -> PocScreen(
                                engine = engine,
                                percent = percent,
                                onPercentChange = { percent = it },
                                log = log,
                                onReset = reset,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        engine.refresh()
    }

    override fun onDestroy() {
        engine.release()
        super.onDestroy()
    }
}

/** Material You when available, otherwise the stock Material 3 light/dark palettes. */
@Composable
private fun MutedTheme(content: @Composable () -> Unit) {
    val darkTheme = isSystemInDarkTheme()
    val context = LocalContext.current
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

@Composable
fun PocScreen(
    engine: ShizukuColorEngine,
    percent: Float,
    onPercentChange: (Float) -> Unit,
    log: String,
    onReset: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ColorControls(engine, percent, onPercentChange, log, onReset)
    }
}

@Composable
fun SettingsScreen(
    engine: ShizukuColorEngine,
    log: String,
    onRestartOnboarding: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.settings_diagnostics),
                style = MaterialTheme.typography.titleMedium,
            )
            Diagnostics(engine, log)
        }

        HorizontalDivider()

        LanguageSection()

        HorizontalDivider()

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.settings_onboarding),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.settings_onboarding_body),
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = onRestartOnboarding) {
                Text(stringResource(R.string.restart_onboarding))
            }
        }
    }
}

/** Language picker for the app. Uses the platform per-app locale on Android 13+. */
@Composable
private fun LanguageSection() {
    val context = LocalContext.current
    val current = AppLocale.currentTag(context)
    val options = listOf(
        AppLocale.SYSTEM to stringResource(R.string.language_system),
        AppLocale.ENGLISH to stringResource(R.string.language_english),
        AppLocale.SPANISH to stringResource(R.string.language_spanish),
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.settings_language),
            style = MaterialTheme.typography.titleMedium,
        )
        Column(Modifier.selectableGroup()) {
            options.forEach { (tag, label) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = current == tag,
                            onClick = { AppLocale.set(context, tag) },
                            role = Role.RadioButton,
                        )
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = current == tag,
                        onClick = null,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(label)
                }
            }
        }
    }
}

/** Read-only status plus the actions that can fix each broken state. */
@Composable
private fun Diagnostics(engine: ShizukuColorEngine, log: String) {
    val state by engine.state.collectAsState()
    val context = LocalContext.current
    val lastMethod = engine.lastMethod

    Text(stringResource(R.string.diagnostics_shizuku, stringResource(shizukuStatus(state))))
    Text(stringResource(R.string.diagnostics_access, stringResource(accessStatus(state))))
    val control = if (state == EngineState.Ready && lastMethod.isNotEmpty()) {
        stringResource(R.string.control_status_working_via, lastMethod)
    } else {
        stringResource(controlStatus(state))
    }
    Text(stringResource(R.string.diagnostics_control, control))
    val result = if (log.isEmpty()) stringResource(R.string.diagnostics_no_result) else log
    Text(stringResource(R.string.diagnostics_last_result, result))

    OutlinedButton(onClick = { engine.refresh() }) { Text(stringResource(R.string.refresh_status)) }
    when {
        state == EngineState.PermissionNeeded ->
            Button(onClick = { engine.requestPermission() }) {
                Text(stringResource(R.string.grant_shizuku_access))
            }
        state == EngineState.ShizukuNotInstalled ->
            Button(onClick = { openShizukuStore(context) }) {
                Text(stringResource(R.string.get_shizuku))
            }
        state == EngineState.ShizukuTooOld ->
            Button(onClick = { openShizukuStore(context) }) {
                Text(stringResource(R.string.update_shizuku))
            }
        state == EngineState.PermissionDenied ||
            state == EngineState.ShizukuNotRunning ||
            state == EngineState.Unknown ->
            OutlinedButton(onClick = { openShizukuApp(context) }) {
                Text(stringResource(R.string.open_shizuku))
            }
    }
}

@StringRes
private fun shizukuStatus(state: EngineState): Int = when (state) {
    EngineState.ShizukuNotInstalled -> R.string.shizuku_status_not_installed
    EngineState.ShizukuNotRunning -> R.string.shizuku_status_not_running
    EngineState.ShizukuTooOld -> R.string.shizuku_status_too_old
    EngineState.Unknown -> R.string.shizuku_status_unknown
    else -> R.string.shizuku_status_running
}

@StringRes
private fun accessStatus(state: EngineState): Int = when (state) {
    EngineState.PermissionNeeded -> R.string.access_status_not_granted
    EngineState.PermissionDenied -> R.string.access_status_denied
    EngineState.Connecting, EngineState.Ready -> R.string.access_status_granted
    else -> R.string.access_status_unknown
}

@StringRes
private fun controlStatus(state: EngineState): Int = when (state) {
    EngineState.Ready -> R.string.control_status_ready_untested
    EngineState.Connecting -> R.string.control_status_connecting
    EngineState.PermissionNeeded -> R.string.control_status_waiting_for_access
    EngineState.PermissionDenied -> R.string.control_status_blocked
    else -> R.string.control_status_unavailable
}

@StringRes
private fun engineStateLabel(state: EngineState): Int = when (state) {
    EngineState.Unknown -> R.string.engine_state_unknown
    EngineState.ShizukuNotInstalled -> R.string.engine_state_shizuku_not_installed
    EngineState.ShizukuNotRunning -> R.string.engine_state_shizuku_not_running
    EngineState.ShizukuTooOld -> R.string.engine_state_shizuku_too_old
    EngineState.PermissionNeeded -> R.string.engine_state_permission_needed
    EngineState.PermissionDenied -> R.string.engine_state_permission_denied
    EngineState.Connecting -> R.string.engine_state_connecting
    EngineState.Ready -> R.string.engine_state_ready
}

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

private fun openShizukuApp(context: Context) {
    context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { intent ->
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

private fun openShizukuStore(context: Context) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: Exception) {
    }
}

/** The engine state, slider and reset button shared by the PoC and settings screens. */
@Composable
private fun ColorControls(
    engine: ShizukuColorEngine,
    percent: Float,
    onPercentChange: (Float) -> Unit,
    log: String,
    onReset: () -> Unit,
) {
    val state by engine.state.collectAsState()

    Text(stringResource(R.string.engine_state, stringResource(engineStateLabel(state))))
    if (state == EngineState.PermissionNeeded) {
        Button(onClick = { engine.requestPermission() }) {
            Text(stringResource(R.string.grant_shizuku_access))
        }
    }
    Text(stringResource(R.string.color_level, percent.roundToInt()))
    Slider(
        value = percent,
        onValueChange = onPercentChange,
        valueRange = 0f..100f,
        enabled = state == EngineState.Ready,
    )
    Button(onClick = onReset, enabled = state == EngineState.Ready) {
        Text(stringResource(R.string.reset_full_color))
    }
    if (log.isNotEmpty()) Text(log)
}
