package com.kineticos.companion.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ble.fake.FakeRpcClient
import com.kineticos.companion.ble.fake.FakeTransport
import com.kineticos.companion.ble.transport.TransportState
import com.kineticos.companion.ui.theme.KineticTheme
import kotlinx.coroutines.launch

/** Dashboard wired to the in-memory fake transport so the shell has something live to show. */
@Composable
fun DashboardScreen(modifier: Modifier = Modifier) {
    val transport = remember { FakeTransport() }
    val client = remember { FakeRpcClient(transport) }
    val state by transport.state.collectAsState()
    var deviceLine by remember { mutableStateOf("No device") }
    val scope = rememberCoroutineScope()

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Dashboard", style = MaterialTheme.typography.headlineMedium)
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Transport: ${state.label()}")
                Text(deviceLine, style = MaterialTheme.typography.bodyMedium)
                Button(
                    enabled = state == TransportState.Disconnected,
                    onClick = {
                        scope.launch {
                            transport.connect(FakeTransport.previewDevice)
                            val hs = client.handshake()
                            deviceLine = "${hs.deviceName} - protocol ${hs.protocolMajor}.${hs.protocolMinor} (fake)"
                        }
                    },
                ) { Text("Connect (fake)") }
            }
        }
    }
}

private fun TransportState.label() = when (this) {
    TransportState.Disconnected -> "disconnected"
    TransportState.Connecting -> "connecting"
    TransportState.Connected -> "connected"
    is TransportState.Failed -> "failed: $reason"
}

@Composable
fun StubScreen(title: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("$title - coming soon", style = MaterialTheme.typography.titleMedium)
    }
}

@Preview
@Composable
private fun DashboardPreview() {
    KineticTheme { DashboardScreen() }
}
