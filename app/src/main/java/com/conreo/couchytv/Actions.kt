package com.conreo.couchytv

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

data class TvInputOption(
    val id: String,
    val label: String,
    val isHdmi: Boolean,
)

object Actions {

    fun toast(context: Context, msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun launchApp(context: Context, pkg: String) {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
            ?: pm.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            runCatching { context.startActivity(intent) }
                .onFailure { toast(context, context.getString(R.string.toast_cannot_open)) }
        } else toast(context, context.getString(R.string.toast_no_launchable))
    }

    fun openAppInfo(context: Context, pkg: String) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$pkg")
                )
            )
        }
    }

    fun uninstall(context: Context, pkg: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
        }
    }

    /** Best-effort: clears the app from cached memory. True force-stop is in App info. */
    fun close(context: Context, pkg: String) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        runCatching { am.killBackgroundProcesses(pkg) }
    }

    fun openSystemSettings(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    fun openNetworkSettings(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            .onFailure { openSystemSettings(context) }
    }

    fun openVpnSettings(context: Context) {
        runCatching { context.startActivity(Intent("android.settings.VPN_SETTINGS")) }
            .onFailure { openSystemSettings(context) }
    }

    /** Opens Live TV / DTV on CVTE/Dijitsu/Wisdom Share TVs, falling back to input source or standard TV. */
    fun openLiveTv(context: Context) {
        val attempts = listOf(
            // 1. CVTE / Dijitsu LiveTvGlobal
            Intent(Intent.ACTION_MAIN).apply {
                setClassName("com.cvte.tv.setting", "com.cvte.tv.setting.TvSettingActivity")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            // 2. CVTE Input Source switcher (DTV / ATV / HDMI)
            Intent(Intent.ACTION_VIEW, Uri.parse("alliance://start_signal")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            // 3. Standard Android TV Live Channels
            Intent(Intent.ACTION_VIEW, Uri.parse("content://android.media.tv/channel")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        for (intent in attempts) {
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        toast(context, context.getString(R.string.toast_cannot_open))
    }

    /** Lists hardware passthrough inputs (HDMI 1/2/3, AV, etc.) reported by Android TV's TvInputManager. */
    fun getHardwareInputs(context: Context): List<TvInputOption> = runCatching {
        val tim = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return emptyList()
        tim.tvInputList
            .filter { it.isPassthroughInput }
            .map { info ->
                val custom = if (Build.VERSION.SDK_INT >= 24) info.loadCustomLabel(context)?.toString() else null
                val raw = custom?.takeIf { it.isNotBlank() }
                    ?: info.loadLabel(context)?.toString()?.takeIf { it.isNotBlank() }
                    ?: info.id.substringAfterLast('/')
                TvInputOption(
                    id = info.id,
                    label = raw,
                    isHdmi = info.type == TvInputInfo.TYPE_HDMI || raw.contains("HDMI", ignoreCase = true),
                )
            }
            .sortedWith(compareByDescending<TvInputOption> { it.isHdmi }.thenBy { it.label })
    }.getOrDefault(emptyList())

    /** Opens a specific hardware passthrough input (e.g. HDMI 1, HDMI 2, AV). */
    fun openTvInput(context: Context, inputId: String) {
        val uri = runCatching { TvContract.buildChannelUriForPassthroughInput(inputId) }.getOrNull()
        if (uri != null) {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        openInputSourcePicker(context)
    }

    /** Opens the TV's native Input Source switcher (CVTE / Dijitsu). */
    fun openInputSourcePicker(context: Context) {
        val attempts = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("alliance://start_signal")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent("com.cvte.intent.SHOW_INPUT").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent().apply {
                setClassName("com.cvte.tv.globalui", "com.cvte.tv.globalui.InputSourceActivity")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        for (intent in attempts) {
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        toast(context, context.getString(R.string.toast_cannot_open))
    }

    /** AerialViews screensaver (github.com/theothernt/AerialViews) */
    const val AERIAL_PKG = "com.neilturner.aerialviews"

    fun isInstalled(context: Context, pkg: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    fun openAppStore(context: Context, pkg: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
        }.onFailure {
            toast(context, context.getString(R.string.toast_no_store))
        }
    }

}
