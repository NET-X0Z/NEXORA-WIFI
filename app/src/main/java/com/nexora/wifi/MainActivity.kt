package com.nexora.wifi

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.location.LocationManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val localIp: String = "Belum tersedia",
    val gateway: String = "Belum tersedia",
    val dnsServers: String = "Belum tersedia",
    val networkType: String = "Memeriksa",
    val internetStatus: String = "Memeriksa",
    val connected: Boolean = false
)

class MainActivity : ComponentActivity() {
    private var snapshot by mutableStateOf(WifiSnapshot())
    private var permissionMessage by mutableStateOf(
        "Izin lokasi diperlukan Android untuk menampilkan identitas WiFi tertentu."
    )

    private val locationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val fineGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val coarseGranted = result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

        permissionMessage = when {
            !fineGranted && coarseGranted ->
                "Izin hanya perkiraan. Aktifkan Lokasi presisi untuk mencoba membaca identitas WiFi."
            !fineGranted ->
                "Izin lokasi presisi belum diberikan. SSID/BSSID dapat disamarkan Android."
            !isLocationEnabled() ->
                "Izin tersedia, tetapi layanan Lokasi perangkat sedang mati."
            else ->
                "Izin lokasi presisi aktif. Android atau firmware masih dapat membatasi BSSID."
        }
        refreshNetworkInfo()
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

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun isLocationEnabled(): Boolean {
        val manager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.isLocationEnabled
        } else {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    private fun requestPermissionAndRefresh() {
        val fineGranted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val coarseGranted = hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

        if (fineGranted && coarseGranted) {
            permissionMessage = if (isLocationEnabled()) {
                "Izin lokasi presisi dan layanan Lokasi aktif."
            } else {
                "Izin lokasi aktif, tetapi layanan Lokasi perangkat sedang mati."
            }
            refreshNetworkInfo()
        } else {
            // Android 12+ requires fine and coarse location to be requested together.
            locationPermission.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun refreshNetworkInfo() {
        val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = connectivity.activeNetwork
        val capabilities = activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        val linkProperties = activeNetwork?.let { connectivity.getLinkProperties(it) }

        val isWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val isCellular = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val networkType = when {
            isWifi -> "WiFi"
            isCellular -> "Seluler"
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
            capabilities == null -> "Tidak terhubung"
            else -> "Jaringan lain"
        }

        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val permissionGranted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val locationEnabled = isLocationEnabled()

        // Try both supported sources. Prefer the candidate that actually exposes a valid BSSID,
        // then one with a valid SSID. Android may still mask both values at the OS level.
        val wifiInfoCandidates = mutableListOf<WifiInfo>()
        (capabilities?.transportInfo as? WifiInfo)?.let { wifiInfoCandidates.add(it) }
        try {
            wifiManager.connectionInfo?.let { wifiInfoCandidates.add(it) }
        } catch (_: SecurityException) {
            // Keep the transportInfo candidate if legacy access is restricted.
        }
        val wifiInfo = if (isWifi) {
            wifiInfoCandidates.firstOrNull { it.readableBssid() != null }
                ?: wifiInfoCandidates.firstOrNull { it.readableSsid() != null }
                ?: wifiInfoCandidates.firstOrNull()
        } else {
            null
        }

        val rawSsid = wifiInfo?.readableSsid()
        val validSsid = isWifi && rawSsid != null

        permissionMessage = when {
            !permissionGranted ->
                "Izin lokasi presisi belum aktif; Android dapat menyamarkan identitas WiFi."
            !locationEnabled ->
                "Izin tersedia, tetapi layanan Lokasi perangkat sedang mati."
            else ->
                "Izin presisi dan layanan Lokasi aktif. BSSID tetap dapat dibatasi oleh Android/firmware."
        }

        snapshot = WifiSnapshot(
            ssid = if (validSsid) rawSsid!! else if (isWifi) "Disembunyikan / tidak tersedia" else "Tidak menggunakan WiFi",
            bssid = when {
                !isWifi -> "Tidak menggunakan WiFi"
                !permissionGranted -> "Perlu izin lokasi presisi"
                !locationEnabled -> "Aktifkan layanan Lokasi"
                else -> wifiInfo?.readableBssid() ?: "Disamarkan Android / tidak tersedia"
            },
            frequency = wifiInfo?.frequency?.takeIf { isWifi && it > 0 }?.let { "$it MHz" } ?: "Tidak tersedia",
            rssi = wifiInfo?.rssi?.takeIf { isWifi && it > -127 }?.let { "$it dBm" } ?: "Tidak tersedia",
            linkSpeed = wifiInfo?.linkSpeed?.takeIf { isWifi && it > 0 }?.let { "$it Mbps" } ?: "Tidak tersedia",
            localIp = linkProperties?.localIpAddress() ?: "Tidak tersedia",
            gateway = linkProperties?.defaultGateway() ?: "Tidak tersedia",
            dnsServers = linkProperties?.dnsServers
                ?.mapNotNull { it.hostAddress }
                ?.distinct()
                ?.takeIf { it.isNotEmpty() }
                ?.joinToString(", ") ?: "Tidak tersedia",
            networkType = networkType,
            internetStatus = when {
                capabilities == null -> "Tidak ada jaringan aktif"
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> "Terverifikasi oleh Android"
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> "Jaringan tersedia, internet belum tervalidasi"
                else -> "Tidak ada akses internet terdeteksi"
            },
            connected = isWifi
        )
    }
}

private fun WifiInfo.readableBssid(): String? = try {
    bssid?.takeIf {
        it != "02:00:00:00:00:00" &&
            Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$").matches(it)
    }
} catch (_: SecurityException) {
    null
}

private fun WifiInfo.readableSsid(): String? = try {
    ssid?.removePrefix("\"")?.removeSuffix("\"")
        ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
} catch (_: SecurityException) {
    null
}

private fun LinkProperties.localIpAddress(): String? =
    linkAddresses
        .asSequence()
        .mapNotNull { it.address.hostAddress }
        .firstOrNull { address ->
            !address.startsWith("127.") &&
                address != "::1" &&
                !address.startsWith("fe80:")
        }

private fun LinkProperties.defaultGateway(): String? =
    routes.firstOrNull { it.isDefaultRoute }
        ?.gateway
        ?.takeUnless { it.isAnyLocalAddress }
        ?.hostAddress

@Composable
private fun HomeScreen(
    snapshot: WifiSnapshot,
    permissionMessage: String,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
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
                Text(snapshot.ssid, color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text(
                    if (snapshot.connected) "WiFi aktif / identitas jaringan terbaca"
                    else "Status: ${snapshot.networkType}",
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

        SectionTitle("WIFI DETAILS")
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            DetailRow("BSSID", snapshot.bssid)
            DetailRow("Frekuensi", snapshot.frequency)
            DetailRow("Signal RSSI", snapshot.rssi)
            DetailRow("Link speed", snapshot.linkSpeed)
        }

        SectionTitle("IP & ROUTING")
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            DetailRow("Jenis koneksi", snapshot.networkType)
            DetailRow("IP lokal", snapshot.localIp)
            DetailRow("Gateway", snapshot.gateway)
            DetailRow("DNS server", snapshot.dnsServers)
        }

        SectionTitle("INTERNET STATUS")
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(snapshot.internetStatus, color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Status validasi koneksi berdasarkan NetworkCapabilities Android.",
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Router, contentDescription = null, tint = Accent)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("Permission & platform status", color = Color.White)
                    Text(permissionMessage, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Text("NEXORA-WIFI  •  BUILD 0.2.1", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(12.dp))
            .padding(15.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Muted, style = MaterialTheme.typography.bodyMedium)
        Text(
            value,
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}
