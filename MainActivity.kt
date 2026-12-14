package com.banglacall.app

import android.Manifest
import android.media.MediaPlayer
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Green = Color(0xFF2EA043)
private val Red = Color(0xFFD32F2F)
private val Dark = Color(0xFF1B1B1F)

class MainActivity : ComponentActivity() {
    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SipManager.init(this)
        permLauncher.launch(Manifest.permission.RECORD_AUDIO)
        setContent { MaterialTheme { App() } }
    }
}

@Composable
fun App() {
    var loggedIn by remember { mutableStateOf(SipManager.hasSavedLogin()) }
    when {
        !loggedIn -> LoginScreen { loggedIn = true }
        SipManager.callUi != CallUi.IDLE -> CallScreen()
        else -> MainTabs(onLogout = { SipManager.logout(); loggedIn = false })
    }
}

// ---------- Login ----------
@Composable
fun LoginScreen(onDone: () -> Unit) {
    var server by remember { mutableStateOf(SipManager.savedDomain()) }
    var user by remember { mutableStateOf(SipManager.savedUser()) }
    var pass by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("বাংলা কল", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Green)
        Text("আপনার SIP অ্যাকাউন্টে লগইন করুন", Modifier.padding(bottom = 24.dp))
        OutlinedTextField(server, { server = it.trim() }, label = { Text("সার্ভার / ডোমেইন") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(user, { user = it.trim() }, label = { Text("ইউজারনেম") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(pass, { pass = it }, label = { Text("পাসওয়ার্ড") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { SipManager.login(server, user, pass); onDone() },
            enabled = server.isNotBlank() && user.isNotBlank() && pass.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = Green),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text("লগইন") }
    }
}

// ---------- Main tabs (Zoiper style) ----------
@Composable
fun MainTabs(onLogout: () -> Unit) {
    var tab by remember { mutableIntStateOf(1) }
    var number by remember { mutableStateOf("") }
    Scaffold(
        topBar = { StatusBar() },
        bottomBar = {
            NavigationBar {
                NavItem(tab == 0, { tab = 0 }, Icons.Filled.History, "রিসেন্ট")
                NavItem(tab == 1, { tab = 1 }, Icons.Filled.Dialpad, "ডায়ালপ্যাড")
                NavItem(tab == 2, { tab = 2 }, Icons.Filled.Mic, "রেকর্ডিং")
                NavItem(tab == 3, { tab = 3 }, Icons.Filled.Settings, "সেটিংস")
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> RecentsScreen { number = it; tab = 1 }
                1 -> DialpadScreen(number) { number = it }
                2 -> RecordingsScreen()
                else -> SettingsScreen(onLogout)
            }
        }
    }
}

@Composable
fun RowScope.NavItem(selected: Boolean, onClick: () -> Unit, icon: ImageVector, label: String) {
    NavigationBarItem(selected, onClick, icon = { Icon(icon, label) }, label = { Text(label, fontSize = 11.sp) })
}

@Composable
fun StatusBar() {
    Row(
        Modifier.fillMaxWidth().background(Dark).padding(horizontal = 16.dp, vertical = 14.dp)
            .statusBarsPadding(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape)
            .background(if (SipManager.registered) Color(0xFF4CAF50) else Color(0xFFE53935)))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(SipManager.savedUser().ifEmpty { "বাংলা কল" } + "@" + SipManager.domain,
                color = Color.White, fontSize = 14.sp)
            Text(SipManager.regState, color = Color(0xFFBBBBBB), fontSize = 12.sp)
        }
    }
}

// ---------- Dialpad ----------
private val keys = listOf(
    "1" to "", "2" to "ABC", "3" to "DEF",
    "4" to "GHI", "5" to "JKL", "6" to "MNO",
    "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
    "*" to "", "0" to "+", "#" to ""
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialpadScreen(number: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(number, fontSize = 32.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1)
            if (number.isNotEmpty()) {
                IconButton(onClick = { onChange(number.dropLast(1)) }) {
                    Icon(Icons.Filled.Backspace, "মুছুন")
                }
            }
        }
        Spacer(Modifier.weight(1f))
        for (row in keys.chunked(3)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                for ((d, letters) in row) {
                    Column(
                        Modifier.size(84.dp).clip(CircleShape).combinedClickable(
                            onClick = { onChange(number + d) },
                            onLongClick = { if (d == "0") onChange("$number+") else onChange(number + d) }
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(d, fontSize = 30.sp)
                        if (letters.isNotEmpty()) Text(letters, fontSize = 10.sp, color = Color.Gray)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        FloatingActionButton(
            onClick = { SipManager.call(number) },
            containerColor = if (SipManager.registered) Green else Color.Gray,
            contentColor = Color.White, shape = CircleShape,
            modifier = Modifier.size(72.dp)
        ) { Icon(Icons.Filled.Call, "কল") }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------- Recents ----------
@Composable
fun RecentsScreen(onPick: (String) -> Unit) {
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    if (SipManager.history.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text("কোনো কল নেই", color = Color.Gray) }
        return
    }
    LazyColumn {
        items(SipManager.history) { l ->
            val (icon, tint) = when (l.dir) {
                "out" -> Icons.Filled.CallMade to Green
                "in" -> Icons.Filled.CallReceived to Green
                else -> Icons.Filled.CallMissed to Red
            }
            Row(Modifier.fillMaxWidth().clickable { onPick(l.number) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = tint)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(l.number, fontSize = 17.sp)
                    Text(fmt.format(Date(l.time)) + if (l.secs > 0) " · ${fmtDur(l.secs)}" else "",
                        fontSize = 12.sp, color = Color.Gray)
                }
            }
            HorizontalDivider()
        }
    }
}

fun fmtDur(s: Int) = "%02d:%02d".format(s / 60, s % 60)

// ---------- Call screen ----------
@Composable
fun CallScreen() {
    val ui = SipManager.callUi
    var secs by remember { mutableIntStateOf(0) }
    LaunchedEffect(ui) {
        secs = 0
        if (ui == CallUi.IN_CALL) while (true) { delay(1000); secs++ }
    }
    Column(
        Modifier.fillMaxSize().background(Dark).padding(24.dp).statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(60.dp))
        Text(SipManager.peer, color = Color.White, fontSize = 32.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            when (ui) {
                CallUi.OUTGOING -> "কল হচ্ছে..."
                CallUi.INCOMING -> "ইনকামিং কল"
                else -> fmtDur(secs)
            }, color = Color(0xFFBBBBBB), fontSize = 18.sp
        )
        if (SipManager.isRecording) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FiberManualRecord, null, tint = Red, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("রেকর্ডিং চলছে", color = Red)
            }
        }
        Spacer(Modifier.weight(1f))

        if (ui == CallUi.INCOMING) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                RoundBtn(Icons.Filled.CallEnd, "বাদ", Red) { SipManager.hangup() }
                RoundBtn(Icons.Filled.Call, "ধরুন", Green) { SipManager.answer() }
            }
        } else {
            if (ui == CallUi.IN_CALL) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ToggleBtn(if (SipManager.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        "মিউট", SipManager.muted) { SipManager.toggleMute() }
                    ToggleBtn(Icons.Filled.FiberManualRecord, "রেকর্ড", SipManager.isRecording) {
                        SipManager.toggleRecording()
                    }
                    ToggleBtn(Icons.Filled.VolumeUp, "স্পিকার", SipManager.speaker) {
                        SipManager.toggleSpeaker()
                    }
                }
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (k in listOf('1', '2', '3', '4', '5', '6')) DtmfKey(k)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (k in listOf('7', '8', '9', '*', '0', '#')) DtmfKey(k)
                }
                Spacer(Modifier.height(24.dp))
            }
            RoundBtn(Icons.Filled.CallEnd, "শেষ", Red) { SipManager.hangup() }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
fun DtmfKey(c: Char) {
    TextButton(onClick = { SipManager.sendDtmf(c) }, modifier = Modifier.size(52.dp),
        contentPadding = PaddingValues(0.dp)) {
        Text(c.toString(), color = Color.White, fontSize = 22.sp)
    }
}

@Composable
fun RoundBtn(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FloatingActionButton(onClick, containerColor = color, contentColor = Color.White,
            shape = CircleShape, modifier = Modifier.size(72.dp)) { Icon(icon, label) }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
fun ToggleBtn(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(64.dp).clip(CircleShape)
                .background(if (on) Color.White else Color(0xFF3A3A40)).clickable(onClick = onClick),
            Alignment.Center
        ) {
            Icon(icon, label, tint = if (on && label == "রেকর্ড") Red else if (on) Dark else Color.White)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

// ---------- Recordings ----------
@Composable
fun RecordingsScreen() {
    var refresh by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { player?.release() } }

    val files = remember(refresh) {
        SipManager.recordingsDir.listFiles { f -> f.extension == "wav" }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
    }
    fun stop() { player?.release(); player = null; playing = null }

    if (files.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text("কোনো রেকর্ডিং নেই", color = Color.Gray) }
        return
    }
    LazyColumn {
        items(files, key = { it.absolutePath }) { f ->
            val isPlaying = playing == f.absolutePath
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    if (isPlaying) stop() else {
                        stop()
                        player = MediaPlayer().apply {
                            setDataSource(f.absolutePath); prepare(); start()
                            setOnCompletionListener { stop() }
                        }
                        playing = f.absolutePath
                    }
                }) { Icon(if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow, "প্লে", tint = Green) }
                Column(Modifier.weight(1f)) {
                    Text(prettyName(f), fontSize = 16.sp)
                    Text("${f.length() / 1024} KB", fontSize = 12.sp, color = Color.Gray)
                }
                IconButton(onClick = {
                    if (isPlaying) stop()
                    f.delete(); refresh++
                }) { Icon(Icons.Filled.Delete, "মুছুন", tint = Red) }
            }
            HorizontalDivider()
        }
    }
}

private fun prettyName(f: File): String {
    // 20261214_175500_01712345678.wav
    val p = f.nameWithoutExtension.split("_")
    if (p.size < 3) return f.name
    return try {
        val d = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse(p[0] + "_" + p[1])!!
        p.drop(2).joinToString("_") + " · " + SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(d)
    } catch (e: Exception) { f.name }
}

// ---------- Settings ----------
@Composable
fun SettingsScreen(onLogout: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("স্বয়ংক্রিয় কল রেকর্ডিং", fontSize = 17.sp)
                Text("প্রতিটি কল কানেক্ট হলেই রেকর্ড শুরু হবে", fontSize = 12.sp, color = Color.Gray)
            }
            Switch(SipManager.autoRecord, { SipManager.setAutoRecordPref(it) })
        }
        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Text("অ্যাকাউন্ট: ${SipManager.savedUser()}@${SipManager.savedDomain()}")
        Text("অবস্থা: ${SipManager.regState}", color = Color.Gray)
        if (SipManager.lastError.isNotEmpty()) Text(SipManager.lastError, color = Red, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { SipManager.clearHistory() }, modifier = Modifier.fillMaxWidth()) {
            Text("কল হিস্টোরি মুছুন")
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onLogout, colors = ButtonDefaults.buttonColors(containerColor = Red),
            modifier = Modifier.fillMaxWidth()) { Text("লগআউট") }
        Spacer(Modifier.weight(1f))
        Text("রেকর্ডিং করার আগে অপর পক্ষকে জানানো উচিত; অনেক ক্ষেত্রে তাঁর সম্মতি আইনত প্রয়োজন।",
            fontSize = 11.sp, color = Color.Gray)
    }
}
