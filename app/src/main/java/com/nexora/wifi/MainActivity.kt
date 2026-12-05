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
private fun HomeScreen(snapshot: WifiSnapshot, permissionMessage: String, onRefresh: () -> Unit) {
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
            catch (e: Exception) { "Pemeriksaan gagal: \${e.message ?: e.javaClass.simpleName}" }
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
                Text(if (snapshot.connected) "WiFi aktif / identitas jaringan terbaca" else "Status: \${snapshot.networkType}", color = if (snapshot.connected) Accent else Muted, style = MaterialTheme.typography.bodySmall)
                Button(onClick = onRefresh, colors = ButtonDefaults.buttonColors(containerColor = Accent), shape = RoundedCornerShape(12.dp)) { Text("Perbarui informasi", color = Color(0xFF06111F)) }
            }
        }
        SectionTitle("WIFI DETAILS")
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            DetailRow("BSSID", snapshot.bssid); DetailRow("Frekuensi", snapshot.frequency)
            DetailRow("Signal RSSI", snapshot.rssi); DetailRow("Link speed", snapshot.linkSpeed)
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
        Text("NEXORA-WIFI • BUILD 0.3.0", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
    }
}

private object NetworkDiagnostics {
    private fun validateHost(value: String): String {
        val host = value.trim()
        require(host.isNotEmpty() && host.length <= 253 && host.matches(Regex("[A-Za-z0-9.-]+")) && !host.startsWith("-")) {
            "Masukkan IP atau hostname yang valid."
        }
        return host
    }

    fun ping(value: String): String {
        val host = validateHost(value)
        val address = java.net.InetAddress.getByName(host)
        val start = System.nanoTime()
        val reachable = address.isReachable(2500)
        val ms = (System.nanoTime() - start) / 1_000_000.0
        return if (reachable) "PING \${host} (\${address.hostAddress})\\nBalasan reachability diterima.\\nWaktu: \${"%.2f".format(java.util.Locale.US, ms)} ms"
        else "PING \${host} (\${address.hostAddress})\\nTidak ada balasan ICMP dalam 2,5 detik.\\nICMP mungkin diblokir jaringan/perangkat; ini bukan bukti host mati."
    }

    fun dnsLookup(value: String): String {
        val host = validateHost(value)
        val addresses = java.net.InetAddress.getAllByName(host)
        return "DNS LOOKUP: \${host}\\nDitemukan \${addresses.size} alamat:\\n" +
            addresses.mapIndexed { i, a -> "\${i + 1}. \${a.hostAddress}" }.distinct().joinToString("\\n")
    }

    fun speedTest(): String {
        val connection = (java.net.URL("https://speed.cloudflare.com/__down?bytes=5000000").openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 20000; setRequestProperty("Cache-Control", "no-cache")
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
            return "DOWNLOAD TEST\\nData diterima: \${"%.2f".format(java.util.Locale.US, total / 1_000_000.0)} MB\\nWaktu: \${"%.2f".format(java.util.Locale.US, seconds)} detik\\nKecepatan unduh: \${"%.2f".format(java.util.Locale.US, mbps)} Mbps\\nServer: Cloudflare\\nHasil dipengaruhi server, sinyal, dan kondisi jaringan."
        } finally { connection.disconnect() }
    }

    fun traceroute(value: String): String {
        val host = validateHost(value)
        val destination = java.net.InetAddress.getByName(host).hostAddress
        val output = StringBuilder("TRACEROUTE ke \${host} (\${destination})\\n")
        var reached = false
        for (ttl in 1..8) {
            val process = try {
                ProcessBuilder("ping", "-n", "-c", "1", "-W", "1", "-t", ttl.toString(), host).redirectErrorStream(true).start()
            } catch (_: Exception) {
                return "Traceroute tidak tersedia: utilitas ping tidak dapat dijalankan pada perangkat ini."
            }
            val finished = process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)
            if (!finished) process.destroyForcibly()
            val response = try { process.inputStream.bufferedReader().use { it.readText() } } catch (_: Exception) { "" }
            val hop = Regex("(?:From |from )([0-9]{1,3}(?:\\\\.[0-9]{1,3}){3})").find(response)?.groupValues?.get(1)
                ?: Regex("bytes from ([0-9]{1,3}(?:\\\\.[0-9]{1,3}){3})").find(response)?.groupValues?.get(1)
            output.append(ttl).append(". ").append(hop ?: "* (tidak ada balasan)").append("\\n")
            if (hop == destination && response.contains("bytes from")) { reached = true; break }
        }
        if (!reached) output.append("Tujuan belum terkonfirmasi dalam 8 hop. Router dapat tidak membalas probe.")
        output.append("\\nDibatasi 8 hop untuk menghemat waktu dan trafik.")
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
