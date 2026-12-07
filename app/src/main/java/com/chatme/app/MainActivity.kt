package com.chatme.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ChatMsg(val text: String, val mine: Boolean, val time: String)

fun nowTime(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

fun localIpAddress(): String {
    try {
        val interfaces = NetworkInterface.getNetworkInterfaces()
        while (interfaces.hasMoreElements()) {
            val iface = interfaces.nextElement()
            if (!iface.isUp) continue
            val addresses = iface.inetAddresses
            while (addresses.hasMoreElements()) {
                val addr = addresses.nextElement()
                if (!addr.isLoopbackAddress && addr is Inet4Address) {
                    return addr.hostAddress ?: ""
                }
            }
        }
    } catch (_: Exception) {
    }
    return ""
}

class ChatController {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private val writers = mutableListOf<PrintWriter>()

    var onMessage: ((ChatMsg) -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null

    fun host(port: Int) {
        stop()scope.launch {
            try {
                val server = ServerSocket(port)
                serverSocket = server
                val ip = localIpAddress()
                withContext(Dispatchers.Main) {
                    onStatus?.invoke("مستني حد يدخل على $ip:$port")
                }
                while (true) {
                    val client = server.accept()
                    val writer = PrintWriter(client.getOutputStream(), true)
                    writers.add(writer)
                    withContext(Dispatchers.Main) {
                        onStatus?.invoke("في حد دخل المحادثة ✅")
                    }
                    scope.launch { readLoop(client) }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    onStatus?.invoke("الاستضافة وقفت")
                }
            }
        }
    }

    fun join(ip: String, port: Int) {
        stop()
        scope.launch {
            try {
                val s = Socket(ip, port)
                clientSocket = s
                writers.add(PrintWriter(s.getOutputStream(), true))
                withContext(Dispatchers.Main) {
                    onStatus?.invoke("اتصلت ✅")
                }
                readLoop(s)
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    onStatus?.invoke("مقدرتش أتصل، اتأكد من العنوان والواي فاي")
                }
            }
        }
    }

    private suspend fun readLoop(client: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        onMessage?.invoke(ChatMsg(line, false, nowTime()))
                    }
                    val payload = line
                    writers.forEach { it.println(payload) }
                }
            }
        } catch (_: Exception) {
        } finally {
            withContext(Dispatchers.Main) {
                onStatus?.invoke("انقطع الاتصال")
            }
        }
    }

    fun send(text: String) {
        scope.launch {
            writers.forEach { it.println(text) }
        }
    }

    fun stop() {
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        try {
            clientSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        clientSocket = null
        writers.clear()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF3F8F9)) {
                    ChatMeApp()
                }
            }
        }
    }
}

@Composable
fun ChatMeApp() {
    val controller = remember { ChatController() }
    val messages = remember { mutableStateListOf<ChatMsg>() }
    var screen by remember { mutableStateOf("home") }
    var status by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("") }

    controller.onMessage = { msg ->
        messages.add(msg)
    }
    controller.onStatus = { s ->
        status = s
    }

    if (screen == "home") {
        HomeScreen(
            onHotspot = {
                mode = "hotspot"
                screen = "chat"
            },
            onBluetooth = {
                mode = "bluetooth"
                screen = "chat"
            }
        )
    } else {
        ChatScreen(
            mode = mode,
            status = status,
            messages = messages,
            onBack = {
                controller.stop()
                status = ""
                screen = "home"
            },
            onHost = { controller.host(8080) },
            onJoin = { ip -> controller.join(ip, 8080) },
            onSend = { text ->
                messages.add(ChatMsg(text, true, nowTime()))
                controller.send(text)
            }
        )
    }
}

@Composable
fun HomeScreen(onHotspot: () -> Unit, onBluetooth: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(32.dp))
        Text(
            text = "Chat Me",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1F4E5F)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "تواصل مع الأجهزة القريبة بدون إنترنت",
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            color = Color(0xFF4A6A75)
        )
        Spacer(modifier = Modifier.height(32.dp))

        ModeCard(
            title = "نقطة اتصال",
            subtitle = "افتح نقطة اتصال محلية على المنفذ 8080 أو اتصل بعنوان IP",
            onClick = onHotspot
        )
        Spacer(modifier = Modifier.height(16.dp))
        ModeCard(
            title = "بلوتوث",
            subtitle = "قريبًا في النسخة الجاية",
            onClick = onBluetooth
        )Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "من تصميم يوسف محمود",
            fontSize = 12.sp,
            color = Color(0xFF8AA3AC)
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
fun ModeCard(title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1F4E5F)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = subtitle, fontSize = 14.sp, color = Color(0xFF4A6A75))
        }
    }
}

@Composable
fun ChatScreen(
    mode: String,
    status: String,
    messages: List<ChatMsg>,
    onBack: () -> Unit,
    onHost: () -> Unit,
    onJoin: (String) -> Unit,
    onSend: (String) -> Unit
) {
    var ip by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1F4E5F))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) {
                Text("رجوع", color = Color.White)
            }
            Text(
                text = if (mode == "hotspot") "نقطة اتصال" else "بلوتوث",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
        }

        if (status.isNotEmpty()) {
            Text(
                text = status,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                fontSize = 13.sp,
                color = Color(0xFF4A6A75),
                textAlign = TextAlign.Center
            )
        }

        if (mode == "hotspot") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onHost) {
                    Text("أفتح النقطة")
                }
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },label = { Text("IP") },
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { onJoin(ip) }) {
                    Text("اتصل")
                }
            }
        } else {
            Text(
                text = "البلوتوث هيتبني في النسخة الجاية، استخدم نقطة الاتصال دلوقتي.",
                modifier = Modifier.padding(16.dp),
                fontSize = 14.sp,
                color = Color(0xFF4A6A75)
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.mine) Arrangement.End else Arrangement.Start
                ) {
                    Column(
                        modifier = Modifier
                            .background(
                                color = if (msg.mine) Color(0xFF1F4E5F) else Color(0xFFE3EDF0),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = msg.text,
                            color = if (msg.mine) Color.White else Color(0xFF1F2A2E),
                            fontSize = 15.sp
                        )
                        Text(
                            text = msg.time,
                            color = if (msg.mine) Color(0xFFB9D3DB) else Color(0xFF6E8790),
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                label = { Text("اكتب رسالة") }
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = {
                if (text.isNotBlank()) {
                    onSend(text)
                    text = ""
                }
            }) {
                Text("بعت")
            }
        }
    }
}
