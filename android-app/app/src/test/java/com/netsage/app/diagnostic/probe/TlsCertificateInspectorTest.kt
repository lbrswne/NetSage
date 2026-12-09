package com.netsage.app.diagnostic.probe

import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Principal
import java.security.PublicKey
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.TimeUnit
import javax.security.auth.x500.X500Principal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TlsCertificateInspectorTest {
    @Test
    fun `inspects multi level certificate chain extracts SAN fingerprint and expiring soon flag`() {
        val now = Date()
        val tenDaysLater = Date(now.time + TimeUnit.DAYS.toMillis(10))
        val oneYearLater = Date(now.time + TimeUnit.DAYS.toMillis(365))
        val rsaKey = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public

        val leaf = fakeCert(
            subject = "CN=api.example.com, O=Example Inc",
            issuer = "CN=Example Intermediate CA, O=Example CA",
            notBefore = Date(now.time - TimeUnit.DAYS.toMillis(30)),
            notAfter = tenDaysLater,
            publicKey = rsaKey,
            sigAlg = "SHA256withRSA",
            sans = listOf(listOf(2, "api.example.com"), listOf(2, "*.example.com"), listOf(7, "93.184.216.34")),
            encodedBytes = byteArrayOf(1, 2, 3, 4),
        )
        val intermediate = fakeCert(
            subject = "CN=Example Intermediate CA, O=Example CA",
            issuer = "CN=Example Root CA, O=Example CA",
            notBefore = Date(now.time - TimeUnit.DAYS.toMillis(100)),
            notAfter = oneYearLater,
            publicKey = rsaKey,
            sigAlg = "SHA256withRSA",
            encodedBytes = byteArrayOf(5, 6, 7, 8),
        )
        val root = fakeCert(
            subject = "CN=Example Root CA, O=Example CA",
            issuer = "CN=Example Root CA, O=Example CA",
            notBefore = Date(now.time - TimeUnit.DAYS.toMillis(500)),
            notAfter = oneYearLater,
            publicKey = rsaKey,
            sigAlg = "SHA256withRSA",
            encodedBytes = byteArrayOf(9, 10, 11, 12),
        )

        val inspection = TlsChainInspection.inspect(
            protocol = "TLSv1.3",
            cipherSuite = "TLS_AES_256_GCM_SHA384",
            alpnProtocol = "h2",
            hostnameVerified = true,
            peerCertificates = listOf(leaf, intermediate, root),
            now = now,
        )

        assertEquals(3, inspection.chain.size)
        assertTrue(inspection.expiringSoon)
        assertEquals("Leaf 终端证书", inspection.chain[0].role)
        assertEquals("api.example.com", inspection.chain[0].subjectCn)
        assertEquals("RSA 2048-bit", inspection.chain[0].publicKeySummary)
        assertEquals(listOf("api.example.com", "*.example.com", "IP:93.184.216.34"), inspection.chain[0].sanEntries)
        assertTrue(inspection.chain[0].sha256Fingerprint.contains(":"))
        assertEquals("Intermediate 中间证书 #1", inspection.chain[1].role)
        assertEquals("Root 根证书", inspection.chain[2].role)
        assertTrue(inspection.chain[2].selfSigned)

        // Round-trip through evidence attributes
        val attrs = mapOf(
            "protocol" to "TLSv1.3",
            "cipherSuite" to "TLS_AES_256_GCM_SHA384",
            "hostnameVerified" to "true",
        ) + inspection.toEvidenceMap()
        val restored = TlsChainInspection.parse(attrs)
        requireNotNull(restored)
        assertEquals("h2", restored.alpnProtocol)
        assertEquals(3, restored.chain.size)
        assertEquals("api.example.com", restored.chain[0].subjectCn)
    }

    @Test
    fun `parses legacy v0_2_0 TLS attributes without tlsChainJson`() {
        val restored = TlsChainInspection.parse(
            mapOf(
                "protocol" to "TLSv1.2",
                "cipherSuite" to "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256",
                "hostnameVerified" to "true",
                "subject" to "CN=legacy.example.com",
                "issuer" to "CN=Legacy CA",
                "notBefore" to "2026-01-01T00:00:00Z",
                "notAfter" to "2027-01-01T00:00:00Z",
            ),
        )
        requireNotNull(restored)
        assertEquals("TLSv1.2", restored.protocol)
        assertEquals(1, restored.chain.size)
        assertEquals("legacy.example.com", restored.chain.first().subjectCn)
        assertFalse(restored.expiringSoon)
    }

    private fun fakeCert(
        subject: String,
        issuer: String,
        notBefore: Date,
        notAfter: Date,
        publicKey: PublicKey,
        sigAlg: String,
        sans: Collection<List<*>>? = null,
        encodedBytes: ByteArray = byteArrayOf(1),
    ): X509Certificate = object : X509Certificate() {
        override fun getSubjectX500Principal(): X500Principal = X500Principal(subject)
        override fun getIssuerX500Principal(): X500Principal = X500Principal(issuer)
        override fun getSubjectAlternativeNames(): Collection<List<*>>? = sans
        override fun getNotBefore(): Date = notBefore
        override fun getNotAfter(): Date = notAfter
        override fun getPublicKey(): PublicKey = publicKey
        override fun getSigAlgName(): String = sigAlg
        override fun getEncoded(): ByteArray = encodedBytes
        override fun checkValidity() {}
        override fun checkValidity(date: Date?) {}
        override fun getVersion(): Int = 3
        override fun getSerialNumber(): BigInteger = BigInteger.ONE
        override fun getIssuerDN(): Principal = issuerX500Principal
        override fun getSubjectDN(): Principal = subjectX500Principal
        override fun getTBSCertificate(): ByteArray = encodedBytes
        override fun getSignature(): ByteArray = byteArrayOf()
        override fun getSigAlgOID(): String = "1.2.840.113549.1.1.11"
        override fun getSigAlgParams(): ByteArray? = null
        override fun getIssuerUniqueID(): BooleanArray? = null
        override fun getSubjectUniqueID(): BooleanArray? = null
        override fun getKeyUsage(): BooleanArray? = null
        override fun getBasicConstraints(): Int = -1
        override fun hasUnsupportedCriticalExtension(): Boolean = false
        override fun getCriticalExtensionOIDs(): MutableSet<String>? = null
        override fun getNonCriticalExtensionOIDs(): MutableSet<String>? = null
        override fun getExtensionValue(oid: String?): ByteArray? = null
        override fun verify(key: PublicKey?) {}
        override fun verify(key: PublicKey?, sigProvider: String?) {}
        override fun toString(): String = subject
    }
}
