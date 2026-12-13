package com.shilapi.xcertplay.network

import com.shilapi.xcertplay.airplay.WirelessNetworkEvent
import java.net.Inet6Address
import java.net.InetAddress
import org.junit.Assert.*
import org.junit.Test

class R33WirelessNetworkTest {
    private val v4 = InetAddress.getByName("192.168.43.1")
    private val link = InetAddress.getByName("fe80::1")
    private val v6 = Inet6Address.getByAddress(null, link.address, 7)
    private val endpoint = CarPlayBonjourEndpoint("test", "192.168.43.2", 7010, null)

    @Test fun bothFamiliesAreLiveOnOneInterfaceAndKeepTheChosenOrder() {
        val candidates = existingWifiHostAddresses(listOf(link, v4), 7)
        val first = wirelessEndpoints(candidates, null, null)
        assertEquals(listOf(v4, v6), first)
        assertEquals(7, (first.last() as Inet6Address).scopeId)
        assertEquals(listOf(v6, v4), wirelessEndpoints(candidates, "IPv6", null))
        assertEquals(listOf(v4), wirelessEndpoints(listOf(v4, link), "IPv6", null))
        assertEquals(listOf(v6), wirelessEndpoints(listOf(v6), "IPv4", v4))
        assertEquals(listOf(v4), wirelessEndpoints(emptyList(), null, v4))
        assertTrue(wirelessEndpoints(emptyList(), null, null).isEmpty())
    }

    @Test fun stalledAddressDoesNotHoldUpAnotherFamilyAndDuplicatesDoNotResetRetries() {
        val queue = CarPlayProbeQueue()
        queue.resolved(endpoint, v4)
        val first = queue.poll(0)!!
        queue.retry(first, 30_000)
        queue.resolved(endpoint, v4)
        queue.resolved(endpoint.copy(host = "fe80::2"), v6)
        assertSame(v6, queue.poll(0)!!.target.address)
        assertNull(queue.poll(0))
        queue.close()
        queue.retry(first, 0)
        queue.resolved(endpoint, v4)
        assertNull(queue.poll(0))
    }

    @Test fun changedPortOrRemovalInvalidatesPendingAttempts() {
        val queue = CarPlayProbeQueue()
        queue.resolved(endpoint, v4)
        val first = queue.poll(0)!!
        queue.retry(first, 0)
        val second = queue.poll(0)!!
        assertEquals(2, second.number)
        queue.resolved(endpoint.copy(port = 7011), v4)
        queue.retry(second, 0)
        val fresh = queue.poll(0)!!
        assertEquals(7011, fresh.target.endpoint.port)
        assertEquals(1, fresh.number)
        assertNull(queue.poll(0))
        queue.retry(fresh, 0)
        queue.removed(endpoint.serviceName, true)
        assertNull(queue.poll(0))
    }

    @Test fun onlyAnActualPhoneResponseCountsAsAcceptance() {
        assertEquals(WirelessNetworkEvent.CONTROL_FOUND, CarPlayBonjourEvent.Resolved(endpoint).networkEvent())
        fun response(status: String?) = CarPlayBonjourEvent.Probed(endpoint, 1, status, null).networkEvent()
        assertEquals(WirelessNetworkEvent.CONTROL_ACCEPTED, response("HTTP/1.1 204 No Content"))
        assertEquals(WirelessNetworkEvent.CONTROL_REFUSED, response("HTTP/1.1 403 Forbidden"))
        assertEquals(WirelessNetworkEvent.CONTROL_NO_REPLY, response(null))
        assertEquals(WirelessNetworkEvent.CONTROL_NO_REPLY, response("private 200"))
    }
}
