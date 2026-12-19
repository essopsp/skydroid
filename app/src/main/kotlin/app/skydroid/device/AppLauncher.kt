package app.skydroid.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface AppLaunchResult {
    data class Launched(val appLabel: String, val packageName: String) : AppLaunchResult
    data class Failed(val message: String) : AppLaunchResult
}

/**
 * Opens installed launcher apps only. The app name is matched by
 * [AppResolver] against real launcher labels and a known alias table, never
 * passed to a shell (CMD-6).
 */
class AppLauncher(private val context: Context) {

    private data class Cache(val at: Long, val apps: List<LaunchableApp>)

    @Volatile
    private var cache: Cache? = null

    fun apps(): List<LaunchableApp> {
        val now = System.currentTimeMillis()
        cache?.let { if (now - it.at < 60_000) return it.apps }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        } catch (_: Exception) {
            emptyList()
        }
        val seen = mutableSetOf<String>()
        val list = mutableListOf<LaunchableApp>()
        for (info in resolved) {
            val activity = info.activityInfo ?: continue
            val packageName = activity.packageName ?: continue
            if (packageName == context.packageName) continue
            val key = packageName + "/" + activity.name
            if (!seen.add(key)) continue
            val label = try {
                info.loadLabel(context.packageManager).toString().trim()
            } catch (_: Exception) {
                ""
            }
            if (label.isBlank()) continue
            list += LaunchableApp(packageName, activity.name, label)
        }
        val result = list.sortedBy { it.normalizedLabel }
        cache = Cache(now, result)
        return result
    }

    suspend fun launch(query: String): AppLaunchResult = withContext(Dispatchers.IO) {
        val installed = apps()
        if (installed.isEmpty()) {
            return@withContext AppLaunchResult.Failed("No apps could be listed on this phone.")
        }
        when (val result = AppResolver.resolve(query, installed)) {
            is AppResolveResult.Found -> launchApp(result.app)
            is AppResolveResult.Ambiguous -> {
                val labels = result.candidates.take(3).joinToString(", ") { it.label }
                AppLaunchResult.Failed("More than one app matches “$query”: $labels. Say the full name.")
            }
            AppResolveResult.NotFound ->
                AppLaunchResult.Failed("I couldn't find an app called “$query”.")
        }
    }

    private fun launchApp(app: LaunchableApp): AppLaunchResult {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.packageName, app.activityName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            context.startActivity(intent)
            AppLaunchResult.Launched(app.label, app.packageName)
        } catch (_: Exception) {
            AppLaunchResult.Failed("Couldn't open ${app.label}.")
        }
    }
}
