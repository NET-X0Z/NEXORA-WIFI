package com.nexora.wifi

import android.Manifest
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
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

data class WifiNetworkItem(val ssid:String,val bssid:String,val frequency:String,val channel:String,val signal:String,val security:String,val connected:Boolean)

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
    private var nearbyNetworks by mutableStateOf<List<WifiNetworkItem>>(emptyList())
    private var scanStatus by mutableStateOf("Tekan Pindai WiFi untuk melihat jaringan sekitar.")
    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) loadScanResults()
        }
    }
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
        androidx.core.content.ContextCompat.registerReceiver(this, scanReceiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        setContent {
            MaterialTheme {
                Surface(color = Background, modifier = Modifier.fillMaxSize()) {
                    HomeScreen(
                        snapshot = snapshot,
                        permissionMessage = permissionMessage,
                        onRefresh = ::requestPermissionAndRefresh,
                        nearbyNetworks = nearbyNetworks,
                        scanStatus = scanStatus,
                        onScanWifi = ::startWifiScan,
                        onOpenWifiSettings = { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                    )
                }
            }
        }
        requestPermissionAndRefresh()
        loadScanResults()
    }

    override fun onDestroy() {
        try { unregisterReceiver(scanReceiver) } catch (_: IllegalArgumentException) { }
        super.onDestroy()
    }

    private fun startWifiScan() {
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) || !isLocationEnabled()) {
            scanStatus = "Aktifkan izin Lokasi presisi dan layanan Lokasi terlebih dahulu."
            requestPermissionAndRefresh()
            return
        }
        val manager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val started = try { manager.startScan() } catch (_: SecurityException) { false }
        scanStatus = if (started) "Pemindaian diminta; menunggu hasil dari Android..." else "Android membatasi scan baru. Menampilkan hasil terakhir yang tersedia."
        loadScanResults()
    }

    @Suppress("DEPRECATION")
    private fun loadScanResults() {
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) || !isLocationEnabled()) return
        val manager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        try {
            val connectedBssid = snapshot.bssid.lowercase()
            nearbyNetworks = manager.scanResults.distinctBy { it.BSSID }.sortedByDescending { it.level }.take(40).map { item ->
                val caps = item.capabilities.uppercase()
                val security = when {
                    caps.contains("SAE") || caps.contains("WPA3") -> "WPA3"
                    caps.contains("WPA2") -> "WPA2"
                    caps.contains("WPA") -> "WPA/WPA2"
                    caps.contains("WEP") -> "WEP (usang)"
                    caps.contains("EAP") -> "Enterprise (EAP)"
                    else -> "Terbuka / tidak terdeteksi"
                }
                val freq = item.frequency
                val channel = when (freq) {
                    in 2412..2472 -> ((freq - 2407) / 5).toString()
                    2484 -> "14"
                    in 5000..5895 -> ((freq - 5000) / 5).toString()
                    in 5955..7115 -> ((freq - 5950) / 5).toString()
                    else -> "-"
                }
                WifiNetworkItem(item.SSID.ifBlank { "SSID tersembunyi" }, item.BSSID, "$freq MHz", channel,
                    item.level.toString() + " dBm", security, item.BSSID.equals(connectedBssid, true))
            }
            scanStatus = if (nearbyNetworks.isEmpty()) "Tidak ada hasil scan. Pastikan WiFi dan Lokasi aktif." else nearbyNetworks.size.toString() + " jaringan terdeteksi. Android dapat menampilkan hasil cache."
        } catch (_: SecurityException) {
            scanStatus = "Akses scan ditolak Android. Periksa izin Lokasi presisi."
        }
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
private fun HomeScreen(snapshot: WifiSnapshot, permissionMessage: String, onRefresh: () -> Unit, nearbyNetworks: List<WifiNetworkItem>, scanStatus: String, onScanWifi: () -> Unit, onOpenWifiSettings: () -> Unit) {
    var target by remember { mutableStateOf("1.1.1.1") }
    var dnsTarget by remember { mutableStateOf("cloudflare.com") }
    var diagnosticResult by remember { mutableStateOf("Pilih pemeriksaan untuk mulai.") }
    var isRunning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun runTask(task: suspend () -> String) {
        if (isRunning) return
        scope.launch {
            isRunning = true
            diagnosticResult = "Menjalankan pemeriksaan..."
            diagnosticResult = try { withContext(Dispatchers.IO) { task() } }
            catch (e: Exception) { "Pemeriksaan gagal: ${e.message ?: e.javaClass.simpleName}" }
            isRunning = false
        }
    }

    Column(Modifier.fillMaxSize().background(Background).verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("NEXORA", color = Color.White, fontSize = 25.sp, letterSpacing = 3.sp)
                Text("WIFI / NETWORK INTELLIGENCE", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
            }
            Icon(Icons.Outlined.Wifi, contentDescription = "WiFi", tint = Accent)
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("CURRENT CONNECTION", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                Text(snapshot.ssid, color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text(if (snapshot.connected) "WiFi aktif / identitas jaringan terbaca" else "Status: ${snapshot.networkType}", color = if (snapshot.connected) Accent else Muted, style = MaterialTheme.typography.bodySmall)
                Button(onClick = onRefresh, colors = ButtonDefaults.buttonColors(containerColor = Accent), shape = RoundedCornerShape(12.dp)) { Text("Perbarui informasi", color = Color(0xFF06111F)) }
            }
        }
        SectionTitle("WIFI DETAILS")
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            DetailRow("BSSID", snapshot.bssid); DetailRow("Frekuensi", snapshot.frequency)
            DetailRow("Signal RSSI", snapshot.rssi); DetailRow("Link speed", snapshot.linkSpeed)
        }
        SectionTitle("NEARBY WIFI NETWORKS")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Jaringan WiFi sekitar", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(scanStatus, color = Muted, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onScanWifi, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Pindai WiFi", color = Color(0xFF06111F)) }
                    Button(onClick = onOpenWifiSettings, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF303846))) { Text("Pengaturan", color = Color.White) }
                }
                if (nearbyNetworks.isEmpty()) Text("Belum ada hasil. Android dapat membatasi pemindaian.", color = Muted)
                nearbyNetworks.forEach { network ->
                    Column(Modifier.fillMaxWidth().background(Color(0xFF0D121A), RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(network.ssid, color = Color.White, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text(if (network.connected) "TERHUBUNG" else "BELUM TERHUBUNG", color = if (network.connected) Accent else Muted, fontSize = 9.sp)
                        }
                        Text("Keamanan: " + network.security + " • Sinyal: " + network.signal, color = Muted, style = MaterialTheme.typography.bodySmall)
                        Text("Kanal " + network.channel + " • " + network.frequency, color = Muted, style = MaterialTheme.typography.bodySmall)
                        Text("BSSID: " + network.bssid, color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text("Password jaringan yang belum terhubung tidak dapat dibaca melalui pemindaian. Gunakan Pengaturan Android untuk meminta akses jaringan.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        SectionTitle("IP & ROUTING")
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            DetailRow("Jenis koneksi", snapshot.networkType); DetailRow("IP lokal", snapshot.localIp)
            DetailRow("Gateway", snapshot.gateway); DetailRow("DNS server", snapshot.dnsServers)
        }
        SectionTitle("INTERNET STATUS")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(snapshot.internetStatus, color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("Status validasi koneksi berdasarkan NetworkCapabilities Android.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        SectionTitle("NETWORK DIAGNOSTICS")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ping & Traceroute", color = Color.White, style = MaterialTheme.typography.titleMedium)
                androidx.compose.material3.OutlinedTextField(
                    value = target, onValueChange = { target = it.trim() }, label = { Text("IP atau hostname") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Accent,
                        unfocusedBorderColor = Muted, focusedLabelColor = Accent, unfocusedLabelColor = Muted, cursorColor = Accent
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { runTask { NetworkDiagnostics.ping(target) } }, enabled = !isRunning, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Ping", color = Color(0xFF06111F)) }
                    Button(onClick = { runTask { NetworkDiagnostics.traceroute(target) } }, enabled = !isRunning, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Traceroute", color = Color(0xFF06111F)) }
                }
                androidx.compose.material3.HorizontalDivider(color = Color(0xFF303846))
                Text("DNS Lookup", color = Color.White, style = MaterialTheme.typography.titleMedium)
                androidx.compose.material3.OutlinedTextField(
                    value = dnsTarget, onValueChange = { dnsTarget = it.trim() }, label = { Text("Domain, contoh: cloudflare.com") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Accent,
                        unfocusedBorderColor = Muted, focusedLabelColor = Accent, unfocusedLabelColor = Muted, cursorColor = Accent
                    )
                )
                Button(onClick = { runTask { NetworkDiagnostics.dnsLookup(dnsTarget) } }, enabled = !isRunning, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Jalankan DNS Lookup", color = Color(0xFF06111F)) }
                androidx.compose.material3.HorizontalDivider(color = Color(0xFF303846))
                Text("Internet Speed Test", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("Tes unduh hingga sekitar 5 MB dari Cloudflare. Data seluler dapat dikenakan biaya operator.", color = Muted, style = MaterialTheme.typography.bodySmall)
                Button(onClick = { runTask { NetworkDiagnostics.speedTest() } }, enabled = !isRunning, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Mulai Speed Test", color = Color(0xFF06111F)) }
                if (isRunning) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.CircularProgressIndicator(color = Accent, modifier = Modifier.height(22.dp))
                    Text("Pemeriksaan berjalan...", color = Muted)
                }
                Text("HASIL PEMERIKSAAN", color = Muted, fontSize = 10.sp, letterSpacing = 1.3.sp)
                Text(diagnosticResult, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Router, contentDescription = null, tint = Accent)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("Permission & platform status", color = Color.White)
                    Text(permissionMessage, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text("NEXORA-WIFI • BUILD 0.5.0", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
    }
}

private object NetworkDiagnostics {
    private fun validateHost(value: String): String {
        val host = value.trim()
        require(host.isNotEmpty() && host.length <= 253 && host.matches(Regex("[A-Za-z0-9.:-]+")) && !host.startsWith("-") && !host.endsWith("-")) {
            "Masukkan IP atau hostname yang valid."
        }
        return host
    }

    private fun runPing(args: List<String>, timeoutSeconds: Long = 12): String {
        val process = ProcessBuilder(listOf("ping") + args).redirectErrorStream(true).start()
        val finished = process.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            throw java.io.IOException("Ping melewati batas waktu.")
        }
        return process.inputStream.bufferedReader().use { it.readText() }
    }

    fun ping(value: String): String {
        val host = validateHost(value)
        val resolved = java.net.InetAddress.getByName(host)
        val output = try {
            runPing(listOf("-n", "-c", "4", "-W", "2", host), 12)
        } catch (e: Exception) {
            val start = System.nanoTime()
            val reachable = resolved.isReachable(2500)
            val ms = (System.nanoTime() - start) / 1_000_000.0
            return "PING $host (${resolved.hostAddress})\nUtilitas ping tidak tersedia; memakai fallback Android.\n" +
                if (reachable) "Host terjangkau (fallback): ${"%.2f".format(java.util.Locale.US, ms)} ms"
                else "Tidak ada balasan. ICMP mungkin diblokir; hasil belum konklusif."
        }
        val times = Regex("time[=<]([0-9.]+)\\s*ms", RegexOption.IGNORE_CASE).findAll(output)
            .mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
        val loss = Regex("(\\d+(?:\\.\\d+)?)%\\s*packet loss", RegexOption.IGNORE_CASE)
            .find(output)?.groupValues?.get(1) ?: "tidak diketahui"
        val average = if (times.isNotEmpty()) times.average() else null
        val jitter = if (times.size > 1) times.zipWithNext { a, b -> kotlin.math.abs(b - a) }.average() else null
        return buildString {
            append("PING $host (${resolved.hostAddress})\n")
            append("Probe terkirim: 4\nBalasan diterima: ${times.size}\nPacket loss: $loss%\n")
            append("RTT rata-rata: ${average?.let { "%.2f ms".format(java.util.Locale.US, it) } ?: "Tidak tersedia"}\n")
            append("Jitter antar-balasan: ${jitter?.let { "%.2f ms".format(java.util.Locale.US, it) } ?: "Tidak cukup sampel"}")
            if (times.isEmpty()) append("\nTidak ada balasan ICMP. Firewall/jaringan dapat memblokir ping.")
        }
    }

    fun dnsLookup(value: String): String {
        val host = validateHost(value)
        val addresses = java.net.InetAddress.getAllByName(host)
        val ipv4 = addresses.filterIsInstance<java.net.Inet4Address>().map { it.hostAddress }.distinct()
        val ipv6 = addresses.filterIsInstance<java.net.Inet6Address>().map { it.hostAddress }.distinct()
        return buildString {
            append("DNS LOOKUP: $host\nRecord A (IPv4):\n")
            append(if (ipv4.isEmpty()) "  Tidak ditemukan\n" else ipv4.joinToString("\n") { "  $it" } + "\n")
            append("Record AAAA (IPv6):\n")
            append(if (ipv6.isEmpty()) "  Tidak ditemukan\n" else ipv6.joinToString("\n") { "  $it" } + "\n")
            append("Resolver Android digunakan; ini bukan query DNS record mentah.")
        }
    }

    fun speedTest(): String {
        val connection = (java.net.URL("https://speed.cloudflare.com/__down?bytes=5000000").openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 30000
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            val start = System.nanoTime()
            var total = 0L
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (total < 5_000_000L) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                }
            }
            val seconds = (System.nanoTime() - start) / 1_000_000_000.0
            require(total > 0 && seconds > 0) { "Tidak ada data yang berhasil diunduh." }
            val mbps = total * 8.0 / seconds / 1_000_000.0
            return "DOWNLOAD TEST\nData diterima: ${"%.2f".format(java.util.Locale.US, total / 1_000_000.0)} MB\nWaktu: ${"%.2f".format(java.util.Locale.US, seconds)} detik\nKecepatan unduh: ${"%.2f".format(java.util.Locale.US, mbps)} Mbps\nServer: Cloudflare\nCatatan: tes download terbatas, bukan pengukuran upload atau paket internet maksimum."
        } finally { connection.disconnect() }
    }

    fun traceroute(value: String): String {
        val host = validateHost(value)
        val destination = java.net.InetAddress.getByName(host).hostAddress
        val output = StringBuilder("TRACEROUTE ke $host (${destination})\n")
        var reached = false
        for (ttl in 1..12) {
            val response = try {
                runPing(listOf("-n", "-c", "1", "-W", "1", "-t", ttl.toString(), host), 3)
            } catch (_: Exception) {
                output.append("$ttl. * (timeout / tidak ada balasan)\n")
                continue
            }
            val fromAddress = Regex("(?:From |from )([0-9]{1,3}(?:\\.[0-9]{1,3}){3})").find(response)?.groupValues?.get(1)
            val replyAddress = Regex("bytes from ([0-9]{1,3}(?:\\.[0-9]{1,3}){3})").find(response)?.groupValues?.get(1)
            val hopAddress = replyAddress ?: fromAddress
            val rtt = Regex("time[=<]([0-9.]+)\\s*ms", RegexOption.IGNORE_CASE).find(response)?.groupValues?.get(1)?.plus(" ms")
            output.append("$ttl. ").append(hopAddress ?: "*").append(rtt?.let { "  $it" } ?: "").append("\n")
            if (replyAddress == destination) { reached = true; break }
        }
        if (reached) output.append("Tujuan tercapai: $destination")
        else output.append("Tujuan belum terkonfirmasi dalam 12 hop. Router dapat tidak membalas probe.")
        output.append("\nTraceroute memakai probe ping dengan TTL; hasil dapat dibatasi jaringan/perangkat.")
        return output.toString()
    }
}
@Composable
private fun SectionTitle(title: String) { Text(title, color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp) }

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(15.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, style = MaterialTheme.typography.bodyMedium)
        Text(value, color = Color.White, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(start = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}
