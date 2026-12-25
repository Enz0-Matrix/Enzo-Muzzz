package ru.enzo.muzzz

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Process
import kotlin.system.exitProcess

/** Runs in a Shizuku process as uid shell, which holds MODIFY_AUDIO_ROUTING. */
@SuppressLint("PrivateApi", "WrongConstant")
class ShellService(context: Context) : IShell.Stub() {
    private val shell = object : ContextWrapper(context) {
        override fun getPackageName() = "com.android.shell"
        override fun getOpPackageName() = "com.android.shell"
        override fun getAttributionSource() =
            AttributionSource.Builder(Process.SHELL_UID).setPackageName("com.android.shell").build()
        override fun getApplicationContext(): Context = this
    }
    private var policy: Any? = null

    override fun destroy() {
        unroute()
        exitProcess(0)
    }

    override fun sh(cmd: String): String {
        val p = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        return p.inputStream.bufferedReader().readText().also { p.waitFor() }
    }

    @Synchronized
    override fun route(uids: IntArray, deviceId: Int): String = try {
        unroute()
        val am = shell.getSystemService(AudioManager::class.java)
        val device = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).first { it.id == deviceId }

        val ruleClass = Class.forName("android.media.audiopolicy.AudioMixingRule")
        val ruleBuilder = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
        val rb = ruleBuilder.getConstructor().newInstance()
        val matchUid = ruleClass.getField("RULE_MATCH_UID").getInt(null)
        val addMixRule = ruleBuilder.getMethod("addMixRule", Int::class.java, Any::class.java)
        uids.forEach { addMixRule.invoke(rb, matchUid, it) }
        val rule = ruleBuilder.getMethod("build").invoke(rb)

        val mixClass = Class.forName("android.media.audiopolicy.AudioMix")
        val mixBuilder = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
        val mb = mixBuilder.getConstructor(ruleClass).newInstance(rule)
        mixBuilder.getMethod("setRouteFlags", Int::class.java)
            .invoke(mb, mixClass.getField("ROUTE_FLAG_RENDER").getInt(null))
        mixBuilder.getMethod("setDevice", AudioDeviceInfo::class.java).invoke(mb, device)
        val mix = mixBuilder.getMethod("build").invoke(mb)

        val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
        val policyBuilder = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
        val pb = policyBuilder.getConstructor(Context::class.java).newInstance(shell)
        policyBuilder.getMethod("addMix", mixClass).invoke(pb, mix)
        val built = policyBuilder.getMethod("build").invoke(pb)
        val code = AudioManager::class.java.getMethod("registerAudioPolicy", policyClass).invoke(am, built) as Int
        if (code == 0) { policy = built; "OK" } else "registerAudioPolicy = $code"
    } catch (e: Throwable) {
        (e.cause ?: e).toString()
    }

    @Synchronized
    override fun unroute() {
        val old = policy ?: return
        val am = shell.getSystemService(AudioManager::class.java)
        runCatching {
            AudioManager::class.java
                .getMethod("unregisterAudioPolicy", Class.forName("android.media.audiopolicy.AudioPolicy"))
                .invoke(am, old)
        }
        policy = null
    }
}
