package io.github.matguitarist.androidlib.discovery

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The phone finds a service it announces itself. Needs Wi-Fi. */
@RunWith(AndroidJUnit4::class)
class ServiceDiscoveryDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val type = "_androidlibtest._tcp"

    private class Announcement : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) = Unit
        override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
    }

    @Before
    fun allowLocalNetwork() {
        if (!LocalNetworkAccess.isMissing(context)) return
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, LocalNetworkAccess.PERMISSION)
        assertFalse(LocalNetworkAccess.isMissing(context))
    }

    private fun announce(name: String, servicePort: Int) = Announcement().also { listener ->
        val info = NsdServiceInfo().apply { serviceName = name; serviceType = type; port = servicePort; setAttribute("v", "1") }
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    @Test
    fun findsWhatIsAnnouncedAndSeesItLeave() = runBlocking {
        val one = announce("AndroidLib one", 4001)
        val two = announce("AndroidLib two", 4002)
        val discovery = ServiceDiscovery(context)
        val found = withTimeout(20_000) { discovery.services("$type.").first { it.size == 2 } }
        assertEquals(listOf(4001, 4002), found.map { it.port })
        assertEquals("1", found[0].txt["v"])
        assertNotNull(discovery.first(type, timeoutMs = 10_000) { it.port == 4002 })
        nsd.unregisterService(one)
        nsd.unregisterService(two)
    }

    @Test
    fun givesUpInTime() = runBlocking {
        assertNull(ServiceDiscovery(context).first("_androidlibnone._tcp", timeoutMs = 1_500))
    }
}
