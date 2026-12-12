package com.mindunlock.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SyncEndpointPolicyTest {
    @Test
    fun explicitHttpsIsPreserved() {
        assertEquals("https://192.168.1.20:8443", SyncEndpointPolicy.baseUrl("https://192.168.1.20", 8443))
    }

    @Test
    fun explicitHttpRemainsAvailableForLegacyLanServers() {
        assertEquals("http://mindunlock-pc.local:82", SyncEndpointPolicy.baseUrl("http://mindunlock-pc.local/", 82))
    }

    @Test
    fun bareHostRequiresTlsByDefault() {
        assertEquals("https://192.168.1.20:82", SyncEndpointPolicy.baseUrl("192.168.1.20", 82))
    }

    @Test
    fun rejectsUnsupportedSchemesAndCredentialsOrPaths() {
        assertThrows(IllegalArgumentException::class.java) {
            SyncEndpointPolicy.baseUrl("ftp://192.168.1.20", 82)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SyncEndpointPolicy.baseUrl("https://user:pass@example.com", 443)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SyncEndpointPolicy.baseUrl("https://example.com/api", 443)
        }
    }

    @Test
    fun rejectsInvalidPortsAndEmptyHosts() {
        assertThrows(IllegalArgumentException::class.java) { SyncEndpointPolicy.baseUrl("", 82) }
        assertThrows(IllegalArgumentException::class.java) { SyncEndpointPolicy.baseUrl("host", 0) }
        assertThrows(IllegalArgumentException::class.java) { SyncEndpointPolicy.baseUrl("host", 65536) }
    }
    @Test
    fun legacyLanOnlyAllowsExplicitLocalPeers() {
        for (ip in listOf("10.0.0.1","172.16.0.1","172.31.255.254","192.168.2.3")) {
            assertEquals("http://$ip:82",SyncEndpointPolicy.baseUrl("http://$ip",82))
            assertEquals(true,SyncEndpointPolicy.privateV4(ip))
        }
        for (host in listOf("172.15.0.1","172.32.0.1","192.169.0.1","127.0.0.1","203.0.113.1","example.com",
            "10.000.1.1","10.0.1.256","10.2.1","10.1.1.2:1","server.local@external","server.local\\foo","10.0.0.2%2F")) {
            assertEquals(false,SyncEndpointPolicy.privateV4(host))
            assertThrows(IllegalArgumentException::class.java) { SyncEndpointPolicy.baseUrl("http://$host",82) }
        }
    }

    @Test
    fun windowsCookiesNeverCrossSchemeOrPort() {
        val jar = SessionCookieJar()
        val host = "192.168.100.27"
        val origin = okhttp3.HttpUrl.Builder().scheme("https").host(host).port(8443).build()
        val cookie = okhttp3.Cookie.Builder().name("session").value("synthetic").hostOnlyDomain(host).build()
        jar.saveFromResponse(origin,listOf(cookie))
        assertEquals(listOf(cookie),jar.loadForRequest(origin))
        assertEquals(emptyList<okhttp3.Cookie>(),jar.loadForRequest(origin.newBuilder().port(82).build()))
        assertEquals(emptyList<okhttp3.Cookie>(),jar.loadForRequest(origin.newBuilder().scheme("http").build()))
    }
}
