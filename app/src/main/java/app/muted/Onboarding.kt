package app.muted

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Onboarding steps. `index` drives the progress bar; error-ish steps share their parent's index. */
enum class Step(val index: Int) {
    WELCOME(0), HOW(1), INSTALL(2), START(3), TOO_OLD(3),
    GRANT(4), CONNECTING(4), DENIED(4), TRY(5), DONE(6)
}

/** Pure function: easy to unit test, and the single source of truth for "where is the user?" */
fun stepFor(state: EngineState, welcomed: Boolean, explained: Boolean, tried: Boolean): Step = when {
    !welcomed -> Step.WELCOME
    !explained -> Step.HOW
    state == EngineState.ShizukuNotInstalled -> Step.INSTALL
    state == EngineState.ShizukuTooOld -> Step.TOO_OLD
    state == EngineState.ShizukuNotRunning || state == EngineState.Unknown -> Step.START
    state == EngineState.PermissionNeeded -> Step.GRANT
    state == EngineState.PermissionDenied -> Step.DENIED
    state == EngineState.Connecting -> Step.CONNECTING
    !tried -> Step.TRY                       // state == Ready
    else -> Step.DONE
}

private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
private const val SHIZUKU_GUIDE = "https://shizuku.rikka.app/guide/setup/"

private fun Context.open(intent: Intent) {
    try { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
}
private fun Context.openUrl(url: String) = open(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

@OptIn(FlowPreview::class)
@Composable
fun OnboardingScreen(engine: ShizukuColorEngine, onFinished: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by engine.state.collectAsState()
    var welcomed by rememberSaveable { mutableStateOf(false) }
    var explained by rememberSaveable { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val step = stepFor(state, welcomed, explained, tried)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LinearProgressIndicator(
            progress = { step.index / 6f },
            modifier = Modifier.fillMaxWidth(),
        )

        when (step) {
            Step.WELCOME -> {
                Title(stringResource(R.string.welcome_title))
                Body(stringResource(R.string.welcome_body))
                Body(stringResource(R.string.welcome_body_setup))
                Button(onClick = { welcomed = true }) { Text(stringResource(R.string.set_it_up)) }
            }

            Step.HOW -> {
                Title(stringResource(R.string.how_title))
                Body(stringResource(R.string.how_body))
                Button(onClick = { explained = true }) { Text(stringResource(R.string.got_it)) }
            }

            Step.INSTALL -> {
                Title(stringResource(R.string.install_title))
                Body(stringResource(R.string.install_body))
                Button(onClick = { context.openUrl("market://details?id=$SHIZUKU_PKG") }) {
                    Text(stringResource(R.string.get_shizuku))
                }
                Body(stringResource(R.string.install_continue))
            }

            Step.START -> {
                Title(stringResource(R.string.start_title))
                Body(stringResource(R.string.start_body))
                OutlinedButton(onClick = {
                    context.open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                }) { Text(stringResource(R.string.open_developer_options)) }
                OutlinedButton(onClick = {
                    context.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)?.let { context.open(it) }
                }) { Text(stringResource(R.string.open_shizuku)) }
                OutlinedButton(onClick = { context.openUrl(SHIZUKU_GUIDE) }) {
                    Text(stringResource(R.string.open_setup_guide))
                }
                OutlinedButton(onClick = { engine.refresh() }) {
                    Text(stringResource(R.string.check_again))
                }
                Body(stringResource(R.string.start_continue))
            }

            Step.TOO_OLD -> {
                Title(stringResource(R.string.too_old_title))
                Body(stringResource(R.string.too_old_body))
                Button(onClick = { context.openUrl("market://details?id=$SHIZUKU_PKG") }) {
                    Text(stringResource(R.string.update_shizuku))
                }
            }

            Step.GRANT -> {
                Title(stringResource(R.string.grant_title))
                Body(stringResource(R.string.grant_body))
                Button(onClick = { engine.requestPermission() }) {
                    Text(stringResource(R.string.continue_action))
                }
                OutlinedButton(onClick = {
                    context.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)?.let { context.open(it) }
                }) { Text(stringResource(R.string.open_shizuku)) }
            }

            Step.CONNECTING -> {
                Title(stringResource(R.string.connecting_title))
                Body(stringResource(R.string.connecting_body))
            }

            Step.DENIED -> {
                Title(stringResource(R.string.denied_title))
                Body(stringResource(R.string.denied_body))
                Button(onClick = {
                    context.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)?.let { context.open(it) }
                }) { Text(stringResource(R.string.open_shizuku)) }
            }

            Step.TRY -> {
                var percent by remember { mutableFloatStateOf(100f) }
                var failure by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(engine) {
                    snapshotFlow { percent.roundToInt() }.drop(1).sample(100).collect { p ->
                        failure = engine.setSaturation(p).exceptionOrNull()?.message
                    }
                }
                Title(stringResource(R.string.try_title))
                Body(stringResource(R.string.try_body))
                Text(
                    stringResource(R.string.color_level, percent.roundToInt()),
                    style = MaterialTheme.typography.titleMedium,
                )
                Slider(value = percent, onValueChange = { percent = it }, valueRange = 0f..100f)
                Body(stringResource(R.string.try_reboot_note))
                failure?.let {
                    Text(
                        stringResource(R.string.try_error, it),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                OutlinedButton(onClick = { percent = 100f; scope.launch { engine.reset() } }) {
                    Text(stringResource(R.string.reset_full_color))
                }
                Button(onClick = { tried = true }, enabled = failure == null) {
                    Text(stringResource(R.string.try_continue))
                }
            }

            Step.DONE -> {
                Title(stringResource(R.string.done_title))
                Body(stringResource(R.string.done_body))
                Button(onClick = onFinished) { Text(stringResource(R.string.done_finish)) }
            }
        }
    }
}

@Composable private fun Title(text: String) =
    Text(text, style = MaterialTheme.typography.headlineSmall)

@Composable private fun Body(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge)
