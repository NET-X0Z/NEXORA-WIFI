package com.nexora.wifi

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

private val Background = Color(0xFF090B0F)
private val Panel = Color(0xFF141922)
private val Accent = Color(0xFF55A8FF)
private val Muted = Color(0xFF929BAA)

data class WifiSnapshot(
    val ssid: String = "Belum tersedia",
    val bssid: String = "Belum tersedia",
    val frequency: String = "Belum tersedia",
    val rssi: String = "Belum tersedia",
    val linkSpeed: String = "Belum tersedia",
    val connected: Boolean = false
)

class MainActivity : ComponentActivity() {
    private var snapshot by mutableStateOf(WifiSnapshot())
    private var permissionMessage by mutableStateOf("Izinkan akses lokasi untuk membaca detail WiFi yang diizinkan Android.")

    private val locationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionMessage = if (granted) {
            "Izin diberikan. Perbarui informasi WiFi."
        } else {
            "Izin ditolak. Android dapat menyembunyikan SSID dan BSSID."
        }
        if (granted) refreshWifiInfo()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(color = Background, modifier = Modifier.fillMaxSize()) {
                    HomeScreen(
                        snapshot = snapshot,
                        permissionMessage = permissionMessage,
                        onRefresh = ::requestPermissionAndRefresh
                    )
                }
            }
        }
        requestPermissionAndRefresh()
    }

    private fun requestPermissionAndRefresh() {
        val permission = Manifest.permission.ACCESS_FINE_LOCATION
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            refreshWifiInfo()
        } else {
            locationPermission.launch(permission)
        }
    }

    @Suppress("DEPRECATION")
    private fun refreshWifiInfo() {
        val manager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val info = manager.connectionInfo
        val ssid = info?.ssid?.removePrefix("\"")?.removeSuffix("\"")
        val validSsid = !ssid.isNullOrBlank() && ssid != "<unknown ssid>"
        snapshot = WifiSnapshot(
            ssid = if (validSsid) ssid!! else "Tidak tersedia dari Android",
            bssid = info?.bssid?.takeIf { it != "02:00:00:00:00:00" } ?: "Disembunyikan Android",
            frequency = info?.frequency?.takeIf { it > 0 }?.let { "$it MHz" } ?: "Tidak tersedia",
            rssi = info?.rssi?.takeIf { it > -127 }?.let { "$it dBm" } ?: "Tidak tersedia",
            linkSpeed = info?.linkSpeed?.takeIf { it > 0 }?.let { "$it Mbps" } ?: "Tidak tersedia",
            connected = validSsid
        )
    }
}

@Composable
private fun HomeScreen(
    snapshot: WifiSnapshot,
    permissionMessage: String,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Background).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("NEXORA", color = Color.White, fontSize = 25.sp, letterSpacing = 3.sp)
                Text("WIFI / NETWORK INTELLIGENCE", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
            }
            Icon(Icons.Outlined.Wifi, contentDescription = "WiFi", tint = Accent)
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("CURRENT CONNECTION", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                Text(
                    snapshot.ssid,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    if (snapshot.connected) "Terhubung / data dari perangkat" else "Status belum dapat dipastikan",
                    color = if (snapshot.connected) Accent else Muted,
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = onRefresh,
                    colors = ButtonDefaults.buttonColors(containerColor = Accent),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Perbarui informasi", color = Color(0xFF06111F))
                }
            }
        }

        Text("NETWORK DETAILS", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DetailRow("BSSID", snapshot.bssid)
            DetailRow("Frekuensi", snapshot.frequency)
            DetailRow("Signal RSSI", snapshot.rssi)
            DetailRow("Link speed", snapshot.linkSpeed)
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Router, contentDescription = null, tint = Accent)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("Permission & platform status", color = Color.White)
                    Text(permissionMessage, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Text(
            "NEXORA-WIFI  •  BUILD 0.1.0",
            color = Muted,
            fontSize = 10.sp,
            letterSpacing = 1.sp
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(15.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Muted, style = MaterialTheme.typography.bodyMedium)
        Text(value, color = Color.White, style = MaterialTheme.typography.bodyMedium)
    }
}
