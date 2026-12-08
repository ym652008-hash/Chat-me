package com.chatme.app

import android.os.Bundle
import android.content.Intent

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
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
            while (addresses.hasMoreElements()) {val addr = addresses.nextElement()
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
        stop()
        scope.launch {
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
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF3F8F9)) {
                    ChatMeApp()
                }
            }
        }
    }
}

@Composable
fun ChatMeApp() {val controller = remember { ChatController() }
    val messages = remember { mutableStateListOf<ChatMsg>() }
    var screen by remember { mutableStateOf("home") }
    var status by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("chatme", 0) }
    var userName by remember { mutableStateOf(prefs.getString("name", "") ?: "") }
    var showName by remember { mutableStateOf(false) }

    controller.onMessage = { msg -> messages.add(msg) }
    controller.onStatus = { s -> status = s }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        androidx.activity.compose.BackHandler(enabled = screen == "chat") {
                controller.stop()
                status = ""
                screen = "home"
        }
        if (screen == "home") {
            HomeScreen(
                userName = if (userName.isBlank()) "مستخدم Chat Me" else userName,
                onRename = { showName = true },
                onHotspot = {
                    mode = "hotspot"
                    screen = "chat"
                },
                
                onBluetooth = {
                    ctx.startActivity(Intent(ctx, BluetoothChatActivity::class.java))
                    
                    mode = "bluetooth"
                    screen = "home"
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

    if (showName) {
        var draft by remember { mutableStateOf(userName) }
        AlertDialog(
            onDismissRequest = { showName = false },
            title = { Text("اسمك في الشات") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    label = { Text("الاسم") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    userName = draft.trim()
                    prefs.edit().putString("name", userName).apply()
                    showName = false
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showName = false }) { Text("إلغاء") }
            }
        )
    }
}

val Ink = Color(0xFF0E2E2E)
val Teal = Color(0xFF0E5C60)
val TealSoft = Color(0xFFDCEDED)
val MintSoft = Color(0xFFDDF0EC)
val PageBg = Color(0xFFF3F8F8)
val Muted = Color(0xFF6B8285)
val CardBg = Color(0xFFFFFFFF)

@Composable
fun IconChip(tint: Color, bg: Color, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(30.dp))
    }
}

@Composable
fun HomeScreen(
    userName: String,
    onRename: () -> Unit,
    onHotspot: () -> Unit,
    onBluetooth: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {Text(
                text = "Chat Me",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(TealSoft)
                    .clickable { onRename() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("تغيير الاسم", fontSize = 13.sp, color = Teal, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = Teal,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = "Chat Me",
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "مرحباً، $userName",
                fontSize = 14.sp,
                color = Teal,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "تواصل مع الأجهزة القريبة بدون اتصال بالإنترنت. اختر طريقة الاتصال المناسبة لبدء المحادثة فوراً.",
                fontSize = 15.sp,
                color = Muted,
                lineHeight = 24.sp
            )
            Spacer(modifier = Modifier.height(24.dp))

            ModeCard(
                icon = Icons.Filled.Bluetooth,
                title = "بلوتوث",
                subtitle = "استضافة اتصال أو الاتصال مباشرة بجهاز مقترن عبر البلوتوث.",
                onClick = onBluetooth
            )
            Spacer(modifier = Modifier.height(16.dp))
            ModeCard(
                icon = Icons.Filled.Wifi,
                title = "نقطة اتصال",
                subtitle = "افتح نقطة اتصال محلية على المنفذ 8080 أو اتصل بنقطة موجودة عبر عنوان IP.",
                onClick = onHotspot
            )

            Spacer(modifier = Modifier.height(28.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "المحادثات المحفوظة محلياً",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    modifier = Modifier.weight(1f)
                )
                Text("0 محادثات", fontSize = 13.sp, color = Muted)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFFE9F2F2))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {Icon(
                        Icons.Filled.ChatBubbleOutline,
                        contentDescription = null,
                        tint = Teal,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "لا توجد محادثات سابقة بعد",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "عند بدء أي محادثة عبر البلوتوث أو نقطة الاتصال سيتم حفظ رسائلك تلقائياً على جهازك.",
                    fontSize = 13.sp,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )
            }

            Spacer(modifier = Modifier.weight(1f))
            
        }
        Text(
            text = "من تصميم يوسف محمود",
            fontSize = 12.sp,
            color = Color(0xFF9DB2B4),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        )
    }
}

@Composable
fun ModeCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFEFF5F5)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.ChevronLeft,
                        contentDescription = null,
                        tint = Muted,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                IconChip(tint = Teal, bg = MintSoft, icon = icon)
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                fontSize = 14.sp,
                color = Muted,
                lineHeight = 22.sp
            )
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Teal)
                .padding(horizontal = 8.dp, vertical = 10.dp),verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = Color.White
                )
            }
            Text(
                text = if (mode == "hotspot") "نقطة اتصال" else "بلوتوث",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (status.isNotEmpty()) {
            Text(
                text = status,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                fontSize = 13.sp,
                color = Muted,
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
                Button(
                    onClick = onHost,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Teal)
                ) {
                    Text("أفتح النقطة")
                }
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("IP") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { onJoin(ip) },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Teal)
                ) {
                    Text("اتصل")
                }
            }
        } else {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = CardBg)
            ) {
                Text(
                    text = "البلوتوث لسه مش متبني في النسخة دي. استخدم نقطة الاتصال دلوقتي، والبلوتوث هييجي في تحديث جاي.",
                    modifier = Modifier.padding(16.dp),
                    fontSize = 14.sp,
                    color = Muted,
                    lineHeight = 22.sp
                )
            }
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
                            .clip(
                                RoundedCornerShape(
                                    topStart = 18.dp,
                                    topEnd = 18.dp,
                                    bottomEnd = if (msg.mine) 4.dp else 18.dp,bottomStart = if (msg.mine) 18.dp else 4.dp
                                )
                            )
                            .background(if (msg.mine) Teal else Color.White)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = msg.text,
                            color = if (msg.mine) Color.White else Ink,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = msg.time,
                            color = if (msg.mine) Color(0xFFB9D9D9) else Muted,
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
            Button(
                onClick = {
                    if (text.isNotBlank()) {
                        onSend(text)
                        text = ""
                    }
                },
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Teal)
            ) {
                Text("بعت")
            }
        }
    }
}
