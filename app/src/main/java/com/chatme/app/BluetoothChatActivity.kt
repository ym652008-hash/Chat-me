package com.chatme.app

import android.Manifest
import android.bluetooth.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlin.concurrent.thread

private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

private fun btPerms(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        arrayOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE
        )
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

private fun hasBt(ctx: Context): Boolean =
    btPerms().all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

class BluetoothChatActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF3F8F9)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        BtScreen { finish() }
                    }
                }
            }
        }
    }
}

@Composable
fun BtScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val main = remember { Handler(Looper.getMainLooper()) }
    val adapter = remember {
        val m = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        m?.adapter
    }

    var ok by remember { mutableStateOf(hasBt(ctx)) }
    var on by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var bonded by remember { mutableStateOf(listOf<BluetoothDevice>()) }
    var found by remember { mutableStateOf(listOf<BluetoothDevice>()) }
    var scanning by remember { mutableStateOf(false) }
    var peer by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    val msgs = remember { mutableStateListOf<Pair<String, Boolean>>() }
    val sock = remember { arrayOfNulls<BluetoothSocket>(1) }
    val out = remember { arrayOfNulls<OutputStream>(1) }

    fun refresh() {
        if (adapter == null) {
            status = "الجهاز ده مش بيدعم بلوتوث"
            return
        }
        if (!ok) {
            status = "محتاجين إذن البلوتوث"
            return
        }
        on = adapter.isEnabled
        if (!on) {
            status = "البلوتوث مقفول — افتحه الأول"
            return
        }
        bonded = adapter.bondedDevices?.toList() ?: emptyList()
    }

    fun scan() {
        if (adapter == null || !ok || !on) return
        found = emptyList()
        try {
            adapter.cancelDiscovery()
            adapter.startDiscovery()
            status = "بيدوّر على أجهزة حواليك..."
        } catch (e: Exception) {
            status = "مقدرتش أبدأ البحث"
        }
    }

    fun readFrom(s: BluetoothSocket) {
        thread {
            try {
                val ins: InputStream = s.inputStream
                val buf = ByteArray(2048)
                while (true) {
                    val n = ins.read(buf)
                    if (n > 0) {
                        val t = String(buf, 0, n, Charsets.UTF_8)
                        main.post { msgs.add(t to false) }
                    }
                }
            } catch (e: Exception) {
                main.post {
                    msgs.add("انقطع الاتصال" to false)
                    peer = null
                }
            }
        }
    }

    fun attach(s: BluetoothSocket) {
        sock[0] = s
        out[0] = s.outputStream
        val name = try { s.remoteDevice?.name } catch (e: Exception) { null }
        main.post {
            peer = name ?: "جهاز"
            status = ""
            msgs.add("اتوصلت ✅" to false)
        }
        readFrom(s)
    }

    fun connect(dev: BluetoothDevice) {
        if (!ok || !on) return
        try {
            if (dev.bondState != BluetoothDevice.BOND_BONDED) {
                dev.createBond()
                status = "بيتزاوج مع الجهاز... استنى شوية وبعدين دوس عليه تاني"
                return
            }
        } catch (e: Exception) {
            status = "مقدرتش أزاوج الجهاز"
            return
        }
        status = "بيتصل..."
        thread {
            try {
                sock[0]?.close()
                val s = dev.createRfcommSocketToServiceRecord(SPP)
                try { adapter?.cancelDiscovery() } catch (e: Exception) { }
                s.connect()
                attach(s)
            } catch (e: Exception) {
                main.post {
                    status = "مقدرتش أتصل. افتح التطبيق على الجهاز التاني ودوس «استضافة» الأول."
                }
            }
        }
    }

    fun host() {
        status = "مستني حد يتصل..."
        thread {
            var ss: BluetoothServerSocket? = null
            try {
                ss = adapter!!.listenUsingRfcommWithServiceRecord("ChatMe", SPP)
                val s = ss.accept()
                try { ss.close() } catch (e: Exception) { }
                attach(s)
            } catch (e: Exception) {
                try { ss?.close() } catch (e2: Exception) { }
                main.post { status = "الاستضافة وقفت" }
            }
        }
    }

    val ask = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        ok = res.values.all { it }
        if (!ok) status = "لازم توافق على صلاحيات البلوتوث عشان يشتغل"
        else refresh()
    }

    DisposableEffect(ok) {
        if (!ok) {
            return@DisposableEffect onDispose { }
        }
        val rec = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val d = try {
                            if (Build.VERSION.SDK_INT >= 33)
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                            else
                                @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        } catch (e: Exception) {
                            null
                        }
                        if (d != null) {
                            main.post {
                                if (found.none { it.address == d.address }) found = found + d
                            }
                        }
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_STARTED -> main.post { scanning = true }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> main.post {
                        scanning = false
                        if (found.isEmpty()) status = "مفيش أجهزة ظهرت. اتأكد إن الجهاز التاني فاتح البلوتوث."
                    }
                }
            }
        }
        val f = IntentFilter()
        f.addAction(BluetoothDevice.ACTION_FOUND)
        f.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
        f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        try { ctx.registerReceiver(rec, f) } catch (e: Exception) { }
        onDispose { try { ctx.unregisterReceiver(rec) } catch (e: Exception) { } }
    }

    LaunchedEffect(Unit) { if (ok) refresh() }

    val all = (bonded + found).distinctBy { it.address }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع", tint = Color(0xFF0B4F47))
            }
            Text("بلوتوث", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0B4F47))
        }

        if (peer == null) {
            Text(
                status,
                fontSize = 14.sp,
                color = Color(0xFF4A6B66),
                modifier = Modifier.padding(vertical = 12.dp)
            )
            Button(
                onClick = {
                    if (!ok) ask.launch(btPerms())
                    else if (adapter == null || !adapter.isEnabled) {
                        try {
                            ctx.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
                        } catch (e: Exception) { }
                    } else {
                        refresh()
                        scan()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0B4F47))
            ) {
                Text(
                    if (!ok) "اسمح بالبلوتوث"
                    else if (!on) "افتح البلوتوث"
                    else if (scanning) "بيدوّر..."
                    else "دوّر على أجهزة"
                )
            }
            Button(
                onClick = { if (ok && on) host() },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF7FD4C1),
                    contentColor = Color(0xFF0B4F47)
                )
            ) {
                Text("استضافة (استنى حد يتصل)")
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(all) { d ->
                    val n = try { d.name } catch (e: Exception) { null }
                    val a = try { d.address } catch (e: Exception) { "" }
                    val isBonded = try { d.bondState == BluetoothDevice.BOND_BONDED } catch (e: Exception) { false }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clickable { connect(d) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                n ?: "جهاز",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0B4F47)
                            )
                            Text(
                                if (isBonded) a else a + "  •  مش متزاوج",
                                fontSize = 12.sp,
                                color = Color(0xFF4A6B66)
                            )
                        }
                    }
                }
            }
        } else {
            Text(
                "متصل بـ " + (peer ?: ""),
                fontSize = 14.sp,
                color = Color(0xFF0B4F47),
                modifier = Modifier.padding(bottom = 8.dp)
            )
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(msgs) { m ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = if (m.second) Arrangement.Start else Arrangement.End
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (m.second) Color(0xFF0B4F47) else Color.White)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                m.first,
                                color = if (m.second) Color.White else Color(0xFF0B4F47),
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("اكتب رسالة") }
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val t = input.trim()
                        val o = out[0]
                        if (t.isNotEmpty() && o != null) {
                            try {
                                o.write(t.toByteArray(Charsets.UTF_8))
                                o.flush()
                                msgs.add(t to true)
                                input = ""
                            } catch (e: Exception) {
                                status = "مقدرتش أبعت"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0B4F47))
                ) {
                    Text("بعت")
                }
            }
            if (status.isNotEmpty()) {
                Text(
                    status,
                    fontSize = 12.sp,
                    color = Color(0xFFB00020),
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }

        Text(
            "من تصميم يوسف محمود",
            fontSize = 11.sp,
            color = Color(0xFF8AA8A2),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            textAlign = TextAlign.Center
        )
    }
}
