package app.muted

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class ShizukuColorEngine(private val context: Context) : ColorEngine {

    override val id = "shizuku"
    override val supportsContinuousLevel = true

    private val _state = MutableStateFlow<EngineState>(EngineState.Unknown)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile private var service: IColorService? = null

    /** Which backend method last succeeded (for diagnostics and onboarding). */
    @Volatile var lastMethod: String = ""
        private set
    private var bindRequested = false

    private val binderReceived = Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDead = Shizuku.OnBinderDeadListener {
        service = null
        bindRequested = false
        refresh()
    }
    private val permissionResult =
        Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(context.packageName, ColorService::class.java.name))
            .daemon(false)
            .processNameSuffix("color")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = IColorService.Stub.asInterface(binder)
            _state.value = EngineState.Ready
        }
        override fun onServiceDisconnected(name: ComponentName) {
            service = null
            bindRequested = false
            refresh()
        }
    }

    init {
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        refresh()
    }

    /** Call from Activity.onResume too: the user leaves to set Shizuku up and comes back. */
    fun refresh() {
        _state.value = when {
            !isShizukuInstalled() -> EngineState.ShizukuNotInstalled
            !Shizuku.pingBinder() -> EngineState.ShizukuNotRunning
            Shizuku.isPreV11() -> EngineState.ShizukuTooOld
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> {
                bindIfNeeded()
                if (service != null) EngineState.Ready else EngineState.Connecting
            }
            Shizuku.shouldShowRequestPermissionRationale() -> EngineState.PermissionDenied
            else -> EngineState.PermissionNeeded
        }
    }

    fun requestPermission() = Shizuku.requestPermission(REQUEST_CODE)

    private fun bindIfNeeded() {
        if (bindRequested) return
        bindRequested = true
        Shizuku.bindUserService(userServiceArgs, connection)
    }

    private fun isShizukuInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true
    } catch (e: PackageManager.NameNotFoundException) { false }

    override suspend fun setSaturation(percent: Int): Result<Unit> = withContext(Dispatchers.IO) {
        val svc = service ?: return@withContext Result.failure(IllegalStateException("Engine not ready: ${_state.value}"))
        try {
            val error = svc.setSaturation(percent.coerceIn(0, 100) / 100f)
            if (error.isEmpty()) {
                lastMethod = svc.activeMethod()
                Result.success(Unit)
            } else Result.failure(IllegalStateException(error))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override fun release() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permissionResult)
        // Intentionally do NOT reset color here: the setting must outlive the app UI.
        if (bindRequested) Shizuku.unbindUserService(userServiceArgs, connection, true)
    }

    private companion object {
        const val REQUEST_CODE = 1001
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    }
}
