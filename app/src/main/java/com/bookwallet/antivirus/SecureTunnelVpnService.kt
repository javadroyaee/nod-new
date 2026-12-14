package com.bookwallet.antivirus

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor

class SecureTunnelVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP_TUNNEL") {
            stopTunnel()
            return START_NOT_STICKY
        }
        startTunnel()
        return START_STICKY
    }

    private fun startTunnel() {
        try {
            val builder = Builder()
            builder.setSession("NOD32 Secure Tunnel")
            builder.addAddress("10.8.0.2", 32)
            builder.addDnsServer("1.1.1.1")
            builder.addDnsServer("8.8.8.8")
            builder.addAllowedApplication(packageName)

            vpnInterface?.close()
            vpnInterface = builder.establish()
            getSharedPreferences("bw_prefs", Context.MODE_PRIVATE).edit().putBoolean("tunnel_active", true).apply()
        } catch (_: Exception) {
        }
    }

    private fun stopTunnel() {
        try {
            vpnInterface?.close()
            vpnInterface = null
            getSharedPreferences("bw_prefs", Context.MODE_PRIVATE).edit().putBoolean("tunnel_active", false).apply()
            stopSelf()
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }
}