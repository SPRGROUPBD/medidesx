package com.example.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R

class NotificationHelper(private val context: Context) {
    private val channelId = "medidesk_stock_alerts"

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Stock & Expiry Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Low stock, near-expiry, and expired medicine notifications"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun showStockAlertNotification(lowStockCount: Int, nearExpiryCount: Int, expiredCount: Int): Boolean {
        if (!hasNotificationPermission()) return false
        val body = buildString {
            append("Low stock: $lowStockCount • ")
            append("Near expiry: $nearExpiryCount • ")
            append("Expired (blocked): $expiredCount")
        }
        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("MediDesk Inventory Alert")
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(101, notif)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
