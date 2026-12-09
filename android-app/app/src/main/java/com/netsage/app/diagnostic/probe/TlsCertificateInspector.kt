package com.netsage.app.diagnostic.probe

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.security.MessageDigest
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.security.auth.x500.X500Principal

data class CertificateChainNode(
    val index: Int,
    val role: String,
    val subjectCn: String,
    val subjectDn: String,
    val issuerCn: String,
    val issuerDn: String,
    val sanEntries: List<String>,
    val totalSanCount: Int,
    val publicKeySummary: String,
    val signatureAlgorithm: String,
    val notBeforeIso: String,
    val notAfterIso: String,
    val daysRemaining: Long,
    val sha256Fingerprint: String,
    val selfSigned: Boolean,
)

data class TlsChainInspection(
    val protocol: String,
    val cipherSuite: String,
    val alpnProtocol: String?,
    val hostnameVerified: Boolean,
    val expiringSoon: Boolean,
    val chain: List<CertificateChainNode>,
) {
    fun toEvidenceMap(): Map<String, String> = linkedMapOf<String, String>().apply {
        alpnProtocol?.takeIf(String::isNotBlank)?.let { put(KEY_TLS_ALPN, it) }
        put(KEY_TLS_CHAIN_COUNT, chain.size.toString())
        put(KEY_TLS_EXPIRING_SOON, expiringSoon.toString())
        chain.firstOrNull()?.let { leaf ->
            put(KEY_TLS_LEAF_DAYS_REMAINING, leaf.daysRemaining.toString())
            put(KEY_TLS_LEAF_PUBLIC_KEY, leaf.publicKeySummary)
            put(KEY_TLS_LEAF_SIG_ALG, leaf.signatureAlgorithm)
            put(KEY_TLS_LEAF_SHA256, leaf.sha256Fingerprint)
            if (leaf.sanEntries.isNotEmpty()) {
                put(KEY_TLS_LEAF_SANS, leaf.sanEntries.joinToString(", "))
            }
        }
        if (chain.isNotEmpty()) {
            put(KEY_TLS_CHAIN_JSON, gson.toJson(chain))
        }
    }

    companion object {
        const val KEY_TLS_ALPN = "alpn"
        const val KEY_TLS_CHAIN_COUNT = "tlsChainCount"
        const val KEY_TLS_EXPIRING_SOON = "tlsExpiringSoon"
        const val KEY_TLS_LEAF_DAYS_REMAINING = "tlsLeafDaysRemaining"
        const val KEY_TLS_LEAF_PUBLIC_KEY = "tlsLeafPublicKey"
        const val KEY_TLS_LEAF_SIG_ALG = "tlsLeafSignatureAlgorithm"
        const val KEY_TLS_LEAF_SHA256 = "tlsLeafSha256"
        const val KEY_TLS_LEAF_SANS = "tlsLeafSans"
        const val KEY_TLS_CHAIN_JSON = "tlsChainJson"
        const val EXPIRING_SOON_THRESHOLD_DAYS = 14L
        private const val MAX_SANS_STORED = 8
        private val gson = Gson()

        fun inspect(
            protocol: String,
            cipherSuite: String,
            alpnProtocol: String?,
            hostnameVerified: Boolean,
            peerCertificates: List<Certificate>,
            now: Date = Date(),
        ): TlsChainInspection {
            val x509Chain = peerCertificates.filterIsInstance<X509Certificate>()
            val nodes = x509Chain.mapIndexed { index, cert ->
                val selfSigned = cert.subjectX500Principal == cert.issuerX500Principal
                val role = when {
                    index == 0 -> "Leaf 终端证书"
                    index == x509Chain.lastIndex && selfSigned -> "Root 根证书"
                    else -> "Intermediate 中间证书 #$index"
                }
                val allSans = extractSanEntries(cert)
                val diffMs = cert.notAfter.time - now.time
                val daysRemaining = TimeUnit.MILLISECONDS.toDays(diffMs)
                CertificateChainNode(
                    index = index,
                    role = role,
                    subjectCn = extractCommonName(cert.subjectX500Principal),
                    subjectDn = cert.subjectX500Principal.name,
                    issuerCn = extractCommonName(cert.issuerX500Principal),
                    issuerDn = cert.issuerX500Principal.name,
                    sanEntries = allSans.take(MAX_SANS_STORED),
                    totalSanCount = allSans.size,
                    publicKeySummary = describePublicKey(cert),
                    signatureAlgorithm = cert.sigAlgName.orEmpty(),
                    notBeforeIso = cert.notBefore.toInstant().toString(),
                    notAfterIso = cert.notAfter.toInstant().toString(),
                    daysRemaining = daysRemaining,
                    sha256Fingerprint = sha256Fingerprint(cert),
                    selfSigned = selfSigned,
                )
            }
            val leafDays = nodes.firstOrNull()?.daysRemaining
            val expiringSoon = leafDays != null && leafDays in 0..EXPIRING_SOON_THRESHOLD_DAYS
            return TlsChainInspection(
                protocol = protocol,
                cipherSuite = cipherSuite,
                alpnProtocol = alpnProtocol?.takeIf(String::isNotBlank),
                hostnameVerified = hostnameVerified,
                expiringSoon = expiringSoon,
                chain = nodes,
            )
        }

        fun parse(attributes: Map<String, String>): TlsChainInspection? {
            val protocol = attributes["protocol"]?.trim().orEmpty()
            val cipherSuite = attributes["cipherSuite"]?.trim().orEmpty()
            if (protocol.isEmpty() && cipherSuite.isEmpty()) return null

            val alpn = attributes[KEY_TLS_ALPN]?.takeIf(String::isNotBlank)
            val hostnameVerified = attributes["hostnameVerified"]?.toBooleanStrictOrNull() ?: true
            val expiringSoon = attributes[KEY_TLS_EXPIRING_SOON]?.toBooleanStrictOrNull() ?: false
            val rawChainJson = attributes[KEY_TLS_CHAIN_JSON]
            val parsedChain: List<CertificateChainNode> = if (!rawChainJson.isNullOrBlank()) {
                runCatching {
                    val listType = object : TypeToken<List<CertificateChainNode>>() {}.type
                    gson.fromJson<List<CertificateChainNode>>(rawChainJson, listType).orEmpty()
                }.getOrDefault(emptyList())
            } else {
                // Backward compatibility with v0.2.0 stored TLS observations (leaf fields only)
                val subject = attributes["subject"].orEmpty()
                val issuer = attributes["issuer"].orEmpty()
                if (subject.isNotBlank() || issuer.isNotBlank()) {
                    listOf(
                        CertificateChainNode(
                            index = 0,
                            role = "Leaf 终端证书",
                            subjectCn = extractCnFromDnString(subject),
                            subjectDn = subject,
                            issuerCn = extractCnFromDnString(issuer),
                            issuerDn = issuer,
                            sanEntries = emptyList(),
                            totalSanCount = 0,
                            publicKeySummary = attributes[KEY_TLS_LEAF_PUBLIC_KEY].orEmpty(),
                            signatureAlgorithm = attributes[KEY_TLS_LEAF_SIG_ALG].orEmpty(),
                            notBeforeIso = attributes["notBefore"].orEmpty(),
                            notAfterIso = attributes["notAfter"].orEmpty(),
                            daysRemaining = attributes[KEY_TLS_LEAF_DAYS_REMAINING]?.toLongOrNull() ?: -1L,
                            sha256Fingerprint = attributes[KEY_TLS_LEAF_SHA256].orEmpty(),
                            selfSigned = subject.isNotBlank() && subject == issuer,
                        )
                    )
                } else {
                    emptyList()
                }
            }

            return TlsChainInspection(
                protocol = protocol,
                cipherSuite = cipherSuite,
                alpnProtocol = alpn,
                hostnameVerified = hostnameVerified,
                expiringSoon = expiringSoon,
                chain = parsedChain,
            )
        }

        private fun extractSanEntries(cert: X509Certificate): List<String> = runCatching {
            cert.subjectAlternativeNames
                .orEmpty()
                .mapNotNull { entry ->
                    val type = entry.getOrNull(0) as? Int ?: return@mapNotNull null
                    val value = entry.getOrNull(1)?.toString()?.trim()?.takeIf(String::isNotEmpty)
                        ?: return@mapNotNull null
                    when (type) {
                        2 -> value // dNSName
                        7 -> "IP:$value" // iPAddress
                        else -> null
                    }
                }
                .distinct()
        }.getOrDefault(emptyList())

        private fun describePublicKey(cert: X509Certificate): String {
            val key = cert.publicKey
            return when (key) {
                is RSAPublicKey -> "RSA ${key.modulus.bitLength()}-bit"
                is ECPublicKey -> "EC ${key.params?.order?.bitLength() ?: 0}-bit"
                else -> key.algorithm.orEmpty().ifBlank { "Unknown" }
            }
        }

        private fun sha256Fingerprint(cert: X509Certificate): String = runCatching {
            val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            digest.joinToString(":") { byte -> String.format(Locale.US, "%02X", byte) }
        }.getOrDefault("")

        private fun extractCommonName(principal: X500Principal): String =
            extractCnFromDnString(principal.getName(X500Principal.RFC2253))

        internal fun extractCnFromDnString(dn: String): String {
            if (dn.isBlank()) return ""
            val match = Regex("""(?:^|,)\s*CN=([^,]+)""", RegexOption.IGNORE_CASE).find(dn)
            return match?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { dn }
        }
    }
}
