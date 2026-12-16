package com.example.shedule_viewer.update

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.shedule_viewer.BuildConfig
import com.example.shedule_viewer.R
import kotlinx.coroutines.*
import java.io.File

private enum class Step { IDLE, CHECKING, CURRENT, AVAILABLE, DOWNLOADING, READY, PERMISSION, ERROR }

// Use the same signer representation on both sides, including on Android 7 and 8.
@Suppress("DEPRECATION")
internal fun Context.verifyUpdate(file: File, version: String) {
    val flags = PackageManager.GET_SIGNATURES
    val apk = checkNotNull(packageManager.getPackageArchiveInfo(file.absolutePath, flags))
    val installed = packageManager.getPackageInfo(packageName, flags)
    check(apk.packageName == packageName && apk.versionName == version)
    check(PackageInfoCompat.getLongVersionCode(apk) > PackageInfoCompat.getLongVersionCode(installed))
    val signers = installed.signatures
    check(!signers.isNullOrEmpty() && signers.contentEquals(apk.signatures))
}

internal class AppUpdates(app: Application) : AndroidViewModel(app) {
    private val file = File(app.cacheDir, "updates/release.apk")
    private val preferences = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private var release: Release? = null
    private var step by mutableStateOf(Step.IDLE)
    private var progress by mutableIntStateOf(0)
    private var checking = false

    fun checkNow(manual: Boolean = true) {
        if (step != Step.IDLE) return
        if (manual) step = Step.CHECKING
        if (checking) return
        val elapsed = System.currentTimeMillis() - preferences.getLong("checked", 0)
        if (!manual && elapsed in 0 until 6 * 60 * 60 * 1000L) return
        checking = true
        viewModelScope.launch {
            try {
                release = withContext(Dispatchers.IO) { checkRelease(BuildConfig.VERSION_NAME) }
                preferences.edit().putLong("checked", System.currentTimeMillis()).apply()
                step = when {
                    release != null -> Step.AVAILABLE
                    step == Step.CHECKING -> Step.CURRENT
                    else -> Step.IDLE
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (step == Step.CHECKING) step = Step.ERROR
            } finally {
                checking = false
            }
        }
    }

    private fun download() {
        val target = release ?: return
        progress = 0
        step = Step.DOWNLOADING
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    file.parentFile?.mkdirs()
                    target.download(file) { progress = it }
                    getApplication<Application>().verifyUpdate(file, target.version)
                }
                step = Step.READY
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                file.delete()
                step = Step.ERROR
            }
        }
    }

    private fun install(context: Context, settings: (Intent) -> Unit) {
        try {
            if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                step = Step.PERMISSION
                settings(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                return
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            step = Step.IDLE
        } catch (_: Exception) {
            step = Step.ERROR
        }
    }

    @Composable
    fun Dialog() {
        val context = LocalContext.current
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (Build.VERSION.SDK_INT >= 26 && context.packageManager.canRequestPackageInstalls()) {
                step = Step.READY
            } else step = Step.PERMISSION
        }
        val current = step
        if (current == Step.IDLE) return
        if (current == Step.READY) {
            LaunchedEffect(current) { install(context) { launcher.launch(it) } }
            return
        }
        val busy = current == Step.DOWNLOADING || current == Step.CHECKING
        val message = when (current) {
            Step.CHECKING -> stringResource(R.string.update_checking)
            Step.CURRENT -> stringResource(R.string.update_current)
            Step.AVAILABLE -> stringResource(R.string.update_available, release!!.version, release!!.size / 1048576.0)
            Step.DOWNLOADING -> stringResource(R.string.update_progress, progress)
            Step.PERMISSION -> stringResource(R.string.update_permission)
            else -> stringResource(R.string.update_error)
        }
        AlertDialog(
            onDismissRequest = { if (!busy) step = Step.IDLE },
            title = { Text(stringResource(R.string.update_title)) },
            text = { Text(message) },
            confirmButton = {
                when (current) {
                    Step.AVAILABLE -> TextButton(onClick = ::download) { Text(stringResource(R.string.update_action)) }
                    Step.PERMISSION -> TextButton(onClick = { install(context) { launcher.launch(it) } }) {
                        Text(stringResource(R.string.update_settings))
                    }
                    Step.ERROR -> TextButton(onClick = { step = Step.IDLE; checkNow() }) {
                        Text(stringResource(R.string.retry))
                    }
                    else -> Unit
                }
            },
            dismissButton = {
                if (busy) CircularProgressIndicator()
                else TextButton(onClick = { step = Step.IDLE }) {
                    Text(stringResource(if (current == Step.AVAILABLE) R.string.update_later else android.R.string.ok))
                }
            }
        )
    }
}
