package app.skydroid.device

import android.content.Context
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small, truthful device facts the AI can use without touching the screen. */
object DeviceInfo {
    fun describe(context: Context): String {
        val battery = try {
            val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val level = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ?.takeIf { it in 0..100 }
            val charging = try {
                manager?.isCharging == true
            } catch (_: Exception) {
                false
            }
            when {
                level != null -> "battery $level%${if (charging) " (charging)" else ""}"
                else -> "battery level unknown"
            }
        } catch (_: Exception) {
            "battery level unknown"
        }
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val device = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        return "$battery; local time $time; device $device"
    }
}
