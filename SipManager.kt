package com.banglacall.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.linphone.core.Account
import org.linphone.core.Call
import org.linphone.core.Core
import org.linphone.core.CoreListenerStub
import org.linphone.core.Factory
import org.linphone.core.RegistrationState
import org.linphone.core.TransportType
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CallUi { IDLE, OUTGOING, INCOMING, IN_CALL }

object SipManager {
    private lateinit var appCtx: Context
    private lateinit var core: Core
    private var currentCall: Call? = null
    private var started = false

    var regState by mutableStateOf("অফলাইন")
    var registered by mutableStateOf(false)
    var callUi by mutableStateOf(CallUi.IDLE)
    var peer by mutableStateOf("")
    var isRecording by mutableStateOf(false)
    var autoRecord by mutableStateOf(false)
    var muted by mutableStateOf(false)
    var speaker by mutableStateOf(false)
    var domain by mutableStateOf("")
    var lastError by mutableStateOf("")

    data class CallLog(val number: String, val dir: String, val time: Long, val secs: Int)
    val history = mutableStateListOf<CallLog>()
    private var incomingFlag = false
    private var connectedFlag = false

    private fun saveHistory() {
        prefs.edit().putString("history",
            history.take(100).joinToString("\n") { "${it.number}|${it.dir}|${it.time}|${it.secs}" }).apply()
    }

    private fun loadHistory() {
        history.clear()
        (prefs.getString("history", "") ?: "").lines().filter { it.isNotBlank() }.forEach {
            val f = it.split("|")
            if (f.size == 4) history.add(CallLog(f[0], f[1], f[2].toLongOrNull() ?: 0L, f[3].toIntOrNull() ?: 0))
        }
    }

    fun clearHistory() { history.clear(); saveHistory() }

    private val prefs get() = appCtx.getSharedPreferences("bangla_call", Context.MODE_PRIVATE)

    val recordingsDir: File
        get() = File(appCtx.getExternalFilesDir(null), "recordings").also { it.mkdirs() }

    private val listener = object : CoreListenerStub() {
        override fun onAccountRegistrationStateChanged(
            core: Core, account: Account, state: RegistrationState?, message: String
        ) {
            registered = state == RegistrationState.Ok
            regState = when (state) {
                RegistrationState.Ok -> "অনলাইন"
                RegistrationState.Progress -> "সংযোগ হচ্ছে..."
                RegistrationState.Failed -> "লগইন ব্যর্থ"
                else -> "অফলাইন"
            }
            if (state == RegistrationState.Failed) lastError = message
        }

        override fun onCallStateChanged(core: Core, call: Call, state: Call.State?, message: String) {
            when (state) {
                Call.State.IncomingReceived -> {
                    currentCall = call
                    incomingFlag = true
                    connectedFlag = false
                    peer = call.remoteAddress.username ?: call.remoteAddress.asStringUriOnly()
                    callUi = CallUi.INCOMING
                }
                Call.State.OutgoingInit, Call.State.OutgoingProgress, Call.State.OutgoingRinging -> {
                    if (state == Call.State.OutgoingInit) { incomingFlag = false; connectedFlag = false }
                    callUi = CallUi.OUTGOING
                }
                Call.State.StreamsRunning -> {
                    connectedFlag = true
                    callUi = CallUi.IN_CALL
                    if (autoRecord && !isRecording) toggleRecording()
                }
                Call.State.End, Call.State.Error, Call.State.Released -> {
                    if (state == Call.State.Error) lastError = message
                    isRecording = false
                    if (currentCall != null) {
                        val dir = if (!incomingFlag) "out" else if (connectedFlag) "in" else "missed"
                        history.add(0, CallLog(peer, dir, System.currentTimeMillis(), call.duration))
                        saveHistory()
                    }
                    currentCall = null
                    callUi = CallUi.IDLE
                    muted = false
                    speaker = false
                }
                else -> {}
            }
        }
    }

    fun init(context: Context) {
        if (started) return
        appCtx = context.applicationContext
        val factory = Factory.instance()
        core = factory.createCore(null, null, appCtx)
        core.addListener(listener)
        core.start()
        started = true
        autoRecord = prefs.getBoolean("auto_record", false)
        loadHistory()
        val u = prefs.getString("user", null)
        val p = prefs.getString("pass", null)
        val d = prefs.getString("domain", null)
        if (u != null && p != null && d != null) login(d, u, p, save = false)
    }

    fun hasSavedLogin() = prefs.getString("user", null) != null

    fun savedUser() = prefs.getString("user", "") ?: ""
    fun savedDomain() = prefs.getString("domain", "") ?: ""

    fun login(server: String, user: String, pass: String, save: Boolean = true) {
        lastError = ""
        domain = server
        core.clearAllAuthInfo()
        core.clearAccounts()

        val factory = Factory.instance()
        val auth = factory.createAuthInfo(user, null, pass, null, null, server)
        core.addAuthInfo(auth)

        val identity = factory.createAddress("sip:$user@$server")
        val params = core.createAccountParams()
        params.identityAddress = identity
        val serverAddr = factory.createAddress("sip:$server")
        serverAddr?.transport = TransportType.Udp
        params.serverAddress = serverAddr
        params.isRegisterEnabled = true
        val account = core.createAccount(params)
        core.addAccount(account)
        core.defaultAccount = account

        if (save) {
            prefs.edit().putString("user", user).putString("pass", pass)
                .putString("domain", server).apply()
        }
    }

    fun logout() {
        prefs.edit().clear().apply()
        core.clearAccounts()
        core.clearAllAuthInfo()
        registered = false
        regState = "অফলাইন"
    }

    fun setAutoRecordPref(v: Boolean) {
        autoRecord = v
        prefs.edit().putBoolean("auto_record", v).apply()
    }

    private fun newRecordFile(number: String): String {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safe = number.filter { it.isLetterOrDigit() || it == '+' }
        return File(recordingsDir, "${ts}_$safe.wav").absolutePath
    }

    fun call(number: String) {
        val n = number.trim()
        if (n.isEmpty() || !registered) return
        val addr = Factory.instance().createAddress("sip:$n@$domain") ?: return
        val params = core.createCallParams(null) ?: return
        params.isVideoEnabled = false
        params.recordFile = newRecordFile(n)
        peer = n
        currentCall = core.inviteAddressWithParams(addr, params)
    }

    fun answer() {
        val c = currentCall ?: return
        val params = core.createCallParams(c) ?: return
        params.isVideoEnabled = false
        params.recordFile = newRecordFile(peer)
        c.acceptWithParams(params)
    }

    fun hangup() {
        currentCall?.terminate()
    }

    fun toggleRecording() {
        val c = currentCall ?: return
        if (isRecording) {
            c.stopRecording()
            isRecording = false
        } else {
            c.startRecording()
            isRecording = true
        }
    }

    fun toggleMute() {
        muted = !muted
        core.isMicEnabled = !muted
    }

    fun toggleSpeaker() {
        speaker = !speaker
        val devices = core.audioDevices
        val target = devices.firstOrNull {
            if (speaker) it.type == org.linphone.core.AudioDevice.Type.Speaker
            else it.type == org.linphone.core.AudioDevice.Type.Earpiece
        } ?: return
        currentCall?.outputAudioDevice = target
    }

    fun sendDtmf(c: Char) {
        currentCall?.sendDtmf(c)
    }
}
