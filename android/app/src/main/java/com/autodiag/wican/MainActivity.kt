package com.autodiag.wican

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.autodiag.core.capability.Capability
import com.autodiag.core.capability.CapabilityStatus
import com.autodiag.core.capability.VinAudit
import com.autodiag.core.discovery.WiCanMdnsDiscovery
import com.autodiag.core.transport.TransportMode
import com.autodiag.wican.ui.components.InfoTooltip
import com.autodiag.wican.wican.AndroidBleHidScanner
import com.autodiag.wican.wican.AndroidBleHidGattClient
import com.autodiag.wican.wican.BleGattState
import com.autodiag.wican.wican.BleDiscoveredDevice
import com.autodiag.wican.wican.BleScanState
import com.autodiag.wican.ui.components.WiCanProtocolCard
import com.autodiag.wican.ui.theme.AutoDiagTheme
import com.autodiag.wican.viewmodel.ConnectionPhase
import com.autodiag.wican.viewmodel.ConnectionUiState
import com.autodiag.wican.viewmodel.ConnectionViewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val connectionViewModel: ConnectionViewModel by viewModels { ConnectionViewModel.Factory() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val discovery = WiCanMdnsDiscovery(this)
        val bleScanner = AndroidBleHidScanner(this)
        val bleGattClient = AndroidBleHidGattClient(this)
        setContent {
            AutoDiagTheme {
                val conn by connectionViewModel.uiState.collectAsState()
                var permissionMessage by remember { mutableStateOf<String?>(null) }
                val permissionPrefs = remember { getSharedPreferences("runtime_permission_flow", MODE_PRIVATE) }
                val requiredBlePermissions = remember {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                    } else {
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                }
                val blePermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    val allGranted = requiredBlePermissions.all { grants[it] == true || checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
                    permissionPrefs.edit().putBoolean("initial_ble_permission_request_done", true).apply()
                    permissionMessage = if (allGranted) null else "Oprávnění nebyla povolena. Aplikace se na ně nebude znovu automaticky ptát; můžete je povolit v nastavení aplikace."
                }
                LaunchedEffect(Unit) {
                    val missing = requiredBlePermissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                    val alreadyAsked = permissionPrefs.getBoolean("initial_ble_permission_request_done", false)
                    if (missing.isEmpty()) {
                        permissionPrefs.edit().putBoolean("initial_ble_permission_request_done", true).apply()
                    } else if (!alreadyAsked) {
                        // Persist only after the system permission result callback returns.
                        // If the process is killed before the dialog completes, the request
                        // can safely be offered again on the next launch.
                        blePermissionLauncher.launch(missing.toTypedArray())
                    } else {
                        permissionMessage = "Některá oprávnění chybí. Automaticky se na ně znovu ptát nebudeme; můžete je povolit v nastavení aplikace."
                    }
                }
                val requestBleScan = {
                    val missing = requiredBlePermissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                    if (missing.isEmpty()) {
                        permissionMessage = null
                        bleScanner.start()
                    } else {
                        permissionMessage = "Pro BLE vyhledávání povolte oprávnění aplikace v nastavení."
                    }
                }
                val openAppSettings = {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
                if (conn.phase == ConnectionPhase.IDLE) {
                    DiscoveryScreen(
                        discovery,
                        bleScanner = bleScanner,
                        onRequestBleScan = requestBleScan,
                        permissionMessage = permissionMessage,
                        onOpenAppSettings = openAppSettings,
                        onStopBleScan = { bleScanner.stop() },
                        onConnectBleGatt = { address -> bleGattClient.connect(address) },
                        onDisconnectBleGatt = { bleGattClient.disconnect() },
                        bleGattClient = bleGattClient,
                        onConnectElm = { host, port -> connectionViewModel.connectElm327(host, port) },
                        onConnectSlcan = { host, port -> connectionViewModel.connectSlcan(host, port) },
                        onConnectSimulator = { connectionViewModel.connectSimulator() }
                    )
                } else {
                    ConnectionResultScreen(
                        conn,
                        onDisconnect = { connectionViewModel.disconnect() },
                        onRetry = {
                            when (conn.mode) {
                                TransportMode.SIMULATOR -> connectionViewModel.connectSimulator()
                                TransportMode.SLCAN_RAW -> conn.host?.let { connectionViewModel.connectSlcan(it, conn.port ?: 23) }
                                else -> conn.host?.let { connectionViewModel.connectElm327(it, conn.port ?: 3333) }
                            }
                        },
                        onRawCanFilter = connectionViewModel::setRawCanFilter,
                        onRawCanPause = connectionViewModel::toggleRawCanPause,
                        onRawCanClear = connectionViewModel::clearRawCan
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoveryScreen(
    discovery: WiCanMdnsDiscovery,
    bleScanner: AndroidBleHidScanner,
    onRequestBleScan: () -> Unit,
    permissionMessage: String?,
    onOpenAppSettings: () -> Unit,
    onStopBleScan: () -> Unit,
    onConnectBleGatt: (String) -> Unit,
    onDisconnectBleGatt: () -> Unit,
    bleGattClient: AndroidBleHidGattClient,
    onConnectElm: (String, Int) -> Unit,
    onConnectSlcan: (String, Int) -> Unit,
    onConnectSimulator: () -> Unit
) {
    val devices by discovery.devices.collectAsState()
    val state by discovery.state.collectAsState()
    val error by discovery.error.collectAsState()
    val bleDevices by bleScanner.devices.collectAsState()
    val bleState by bleScanner.state.collectAsState()
    val bleGattState by bleGattClient.state.collectAsState()
    var manualIp by remember { mutableStateOf("") }
    var timedOut by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        discovery.start(preferWiCanOnly = false)
        onDispose { discovery.stop(); onStopBleScan(); onDisconnectBleGatt() }
    }
    LaunchedEffect(Unit) {
        timedOut = false
        delay(10_000)
        if (devices.isEmpty()) timedOut = true
    }

    Scaffold { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Připojení k WiCAN", style = MaterialTheme.typography.headlineSmall)
                        Text("Vyhledání adaptéru v místní síti")
                    }
                    InfoTooltip("AutoDiag nejprve hledá WiCAN v místní síti pomocí mDNS. Nalezený endpoint ještě neznamená podporu diagnostických funkcí.")
                }
            }
            if (devices.isNotEmpty()) {
                item { Text("Nalezená zařízení", style = MaterialTheme.typography.titleMedium) }
                items(devices, key = { "${it.hostAddress}:${it.port}:${it.serviceName}" }) { device ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(device.serviceName, style = MaterialTheme.typography.titleMedium)
                            Text("IP: ${device.hostAddress}:${device.port}")
                            Text(if (device.looksLikeWiCan) "Rozpoznáno jako WiCAN" else "Síťová služba – ověření po připojení")
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val (elmHost, elmPort) = device.suggestedElm327Endpoint()
                                val (slHost, slPort) = device.suggestedSlcanEndpoint()
                                Button(onClick = { onConnectElm(elmHost, elmPort) }) { Text("Připojit ELM327") }
                                OutlinedButton(onClick = { onConnectSlcan(slHost, slPort) }) { Text("SLCAN") }
                            }
                        }
                    }
                }
            }
            item {
                BleHidDiscoveryCard(bleDevices, bleState, bleGattState, onRequestBleScan, onStopBleScan, onConnectBleGatt, onDisconnectBleGatt, permissionMessage, onOpenAppSettings)
            }
            item {
                WiCanProtocolCard(onSelect = { mode ->
                    val device = devices.firstOrNull()
                    when (mode) {
                        TransportMode.ELM327 -> if (device != null) { val e = device.suggestedElm327Endpoint(); onConnectElm(e.first, e.second) } else if (manualIp.isNotBlank()) onConnectElm(manualIp.trim(), 3333)
                        TransportMode.SLCAN_RAW -> if (device != null) { val s = device.suggestedSlcanEndpoint(); onConnectSlcan(s.first, s.second) } else if (manualIp.isNotBlank()) onConnectSlcan(manualIp.trim(), 23)
                        TransportMode.SIMULATOR -> onConnectSimulator()
                    }
                })
            }
            item { Text("Stav: ${state.toUiText()}"); error?.let { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (timedOut && devices.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Zařízení nebylo nalezeno", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Text("Zkuste ruční IP, vypnutí izolace Wi-Fi nebo režim Access Point WiCAN.")
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(manualIp, { manualIp = it }, label = { Text("IP adresa WiCAN") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { if (manualIp.isNotBlank()) onConnectElm(manualIp.trim(), 3333) }, enabled = manualIp.isNotBlank()) { Text("ELM327") }
                                OutlinedButton(onClick = { if (manualIp.isNotBlank()) onConnectSlcan(manualIp.trim(), 23) }, enabled = manualIp.isNotBlank()) { Text("SLCAN") }
                                OutlinedButton(onClick = { timedOut = false; discovery.start(preferWiCanOnly = false) }) { Text("Hledat znovu") }
                            }
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Simulátor (bez hardwaru)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text("Deterministický ELM327 transport pro UI a CI testy.")
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onConnectSimulator, modifier = Modifier.fillMaxWidth()) { Text("Připojit simulátor") }
                    }
                }
            }
        }
    }
}

 @Composable
private fun BleHidDiscoveryCard(
    devices: List<BleDiscoveredDevice>, state: BleScanState, gattState: BleGattState,
    onScan: () -> Unit, onStop: () -> Unit, onConnectGatt: (String) -> Unit, onDisconnectGatt: () -> Unit,
    permissionMessage: String?, onOpenAppSettings: () -> Unit
) {
    var selectedAddress by remember { mutableStateOf<String?>(null) }
    val selectedDevice = devices.firstOrNull { it.address == selectedAddress }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Bluetooth tlačítka (BLE HID)", style = MaterialTheme.typography.titleMedium)
            Text("Potřebná oprávnění aplikace žádá společně při prvním spuštění. Skenování trvá nejvýše 12 sekund. Vybrané zařízení lze připojit pouze pro zjištění GATT služeb a vlastností charakteristik; žádná data se nezapisují ani neposílají do vozidla.", style = MaterialTheme.typography.bodySmall)
            permissionMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onOpenAppSettings) { Text("Otevřít nastavení oprávnění") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onScan, enabled = state !is BleScanState.Scanning) { Text("Vyhledat BLE zařízení") }
                if (state is BleScanState.Scanning) OutlinedButton(onClick = onStop) { Text("Zastavit") }
            }
            Text(when (state) {
                BleScanState.Idle -> "Stav: připraveno"
                BleScanState.Scanning -> "Stav: vyhledávám…"
                BleScanState.Complete -> "Stav: dokončeno"
                is BleScanState.Error -> "Chyba: " + state.message
            }, style = MaterialTheme.typography.bodySmall)
            devices.forEach { device ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(device.name ?: "Neznámé BLE zařízení", fontWeight = FontWeight.Medium)
                        Text(device.address + " · RSSI " + device.rssi + " dBm" + if (device.advertisesHidService) " · HID service 0x1812" else " · HID nepotvrzen", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = { selectedAddress = device.address }) {
                        Text(if (selectedAddress == device.address) "Vybráno" else "Vybrat")
                    }
                }
            }
            selectedDevice?.let {
                Text("Vybrané zařízení: ${it.name ?: "Neznámé BLE zařízení"} (${it.address})", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = { onConnectGatt(it.address) },
                    enabled = gattState !is BleGattState.Connecting && gattState !is BleGattState.DiscoveringServices
                ) { Text("Připojit a prozkoumat služby") }
            }
            when (gattState) {
                BleGattState.Idle -> Text("GATT: nepřipojeno", style = MaterialTheme.typography.bodySmall)
                BleGattState.Connecting -> Text("GATT: navazuji spojení…", style = MaterialTheme.typography.bodySmall)
                BleGattState.DiscoveringServices -> Text("GATT: zjišťuji služby…", style = MaterialTheme.typography.bodySmall)
                is BleGattState.Error -> Text("GATT chyba: ${gattState.message}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                is BleGattState.Connected -> {
                    Text("GATT připojeno: ${gattState.deviceName ?: "Neznámé zařízení"} · ${gattState.address}", style = MaterialTheme.typography.bodySmall)
                    Text("Nalezeno služeb: ${gattState.services.size}", style = MaterialTheme.typography.bodySmall)
                    gattState.services.forEach { service ->
                        Text("${service.uuid}${if (service.isPrimary) " · primární" else " · sekundární"} · charakteristik: ${service.characteristics.size}", style = MaterialTheme.typography.bodySmall)
                        service.characteristics.forEach { characteristic ->
                            val properties = buildList {
                                if (characteristic.readable) add("READ")
                                if (characteristic.writable) add("WRITE")
                                if (characteristic.notifiable) add("NOTIFY")
                                if (characteristic.indicatable) add("INDICATE")
                            }.joinToString("/")
                            Text("  ${characteristic.uuid} · ${properties.ifBlank { "bez běžných vlastností" }}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("Pouze metadata GATT. Charakteristiky se nečtou ani nezapisují, notifikace se nezapínají a HID reporty se nezpracovávají.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onDisconnectGatt) { Text("Odpojit BLE") }
                }
            }
        }
    }
}

@Composable
private fun ConnectionResultScreen(
    state: ConnectionUiState,
    onDisconnect: () -> Unit,
    onRetry: () -> Unit,
    onRawCanFilter: (String) -> Unit,
    onRawCanPause: () -> Unit,
    onRawCanClear: () -> Unit
) {
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text("Spojení", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("${state.phase.labelCs} · ${state.host ?: "—"}:${state.port ?: "—"} · ${state.mode ?: ""}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Transport: ${state.mode ?: "—"} · ${state.transportState ?: "—"} · RX ${state.transportMetrics.rxBytes} B · TX ${state.transportMetrics.txBytes} B", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            when (state.phase) {
                ConnectionPhase.CONNECTING, ConnectionPhase.INITIALIZING_ELM, ConnectionPhase.DISCOVERING_CAPABILITIES -> {
                    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(); Spacer(Modifier.height(12.dp)); Text(state.phase.labelCs)
                    }
                }
                ConnectionPhase.ERROR -> {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Spojení selhalo", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp)); Text(state.errorMessage ?: "Neznámá chyba")
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onClick = onRetry) { Text("Zkusit znovu") }; OutlinedButton(onClick = onDisconnect) { Text("Zpět") } }
                        }
                    }
                }
                ConnectionPhase.READY -> {
                    if (state.linkOnly && state.mode == TransportMode.SLCAN_RAW) {
                        RawCanMonitorScreen(
                            state = state.rawCanMonitor,
                            onFilterChanged = onRawCanFilter,
                            onPauseToggle = onRawCanPause,
                            onClear = onRawCanClear,
                            onDisconnect = onDisconnect
                        )
                    } else {
                        if (state.mode == TransportMode.SIMULATOR) Text("SIMULÁTOR – syntetická data, ne data z vozidla", style = MaterialTheme.typography.labelLarge)
                        state.snapshot?.vehicleIdentity?.vin?.let { vin -> Text("VIN vozidla", style = MaterialTheme.typography.labelMedium); Text(vin, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                        state.snapshot?.vinAudit?.let { VinAuditCard(it) }
                        Spacer(Modifier.height(8.dp))
                        val caps = state.snapshot?.capabilities?.values?.toList().orEmpty()
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(caps, key = { it.id }) { CapabilityCard(it) } }
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onDisconnect, Modifier.fillMaxWidth()) { Text("Odpojit") }
                    }
                }
                ConnectionPhase.IDLE -> Unit
            }
        }
    }
}

@Composable
private fun VinAuditCard(audit: VinAudit) {
    if (audit.ecuRecords.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Kontrola VIN v řídicích jednotkách", fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            if (audit.hasMismatch) {
                Text("⚠ NESHODA VIN", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                Text("VIN vozidla: ${audit.referenceVin ?: "—"}")
                audit.ecuRecords.forEach { record ->
                    val mismatch = audit.referenceVin != null && record.vin != audit.referenceVin
                    Text("${record.displayEcu}: ${record.vin}${if (mismatch) "  ← ODLIŠNÉ VIN" else ""}", color = if (mismatch) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
            } else {
                Text("✓ VIN je konzistentní ve všech rozpoznaných ECU odpovědích", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun CapabilityCard(cap: Capability) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(cap.displayName, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(when (cap.status) { CapabilityStatus.AVAILABLE -> "Dostupné"; CapabilityStatus.PARTIAL -> "Částečně"; CapabilityStatus.UNAVAILABLE -> "Nedostupné"; CapabilityStatus.UNKNOWN -> "Neznámé"; CapabilityStatus.ERROR -> "Chyba" })
            }
            cap.detail?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            cap.userMessage?.let { InfoTooltip(it) }
        }
    }
}

private fun WiCanMdnsDiscovery.State.toUiText(): String = when (this) {
    WiCanMdnsDiscovery.State.IDLE -> "Připraveno"
    WiCanMdnsDiscovery.State.DISCOVERING -> "Vyhledávám WiCAN…"
    WiCanMdnsDiscovery.State.COMPLETE -> "Vyhledávání dokončeno"
    WiCanMdnsDiscovery.State.ERROR -> "Chyba vyhledávání"
}
