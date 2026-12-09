package com.netsage.app.diagnostic.probe

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.IDN
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import java.security.cert.CertPathValidatorException
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class AndroidProbeRunner(
    context: Context,
    private val snapshotReader: NetworkSnapshotReader = AndroidNetworkSnapshotReader(context),
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val elapsedClock: () -> Long = SystemClock::elapsedRealtime,
    private val tcpSampleIntervalMillis: Long = DEFAULT_TCP_SAMPLE_INTERVAL_MILLIS,
) : ProbeRunner {
    private val connectivityManager =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override suspend fun captureNetworkSnapshot(): NetworkSnapshot = snapshotReader.read()

    override suspend fun run(
        request: ProbeRequest,
        onObservation: suspend (ProbeObservation) -> Unit,
    ): ProbeRunResult {
        val runStartedAt = wallClock()
        val runStartedElapsed = elapsedClock()
        val snapshot = captureNetworkSnapshot()
        val observations = mutableListOf<ProbeObservation>()
        val validationError = validate(request)

        if (validationError != null) {
            ProbeKind.entries.forEach { kind ->
                val observation = failedObservation(
                    kind = kind,
                    target = request.displayTarget(kind),
                    code = "INVALID_TARGET",
                    message = validationError,
                )
                observations += observation
                onObservation(observation)
            }
            return ProbeRunResult(
                snapshot = snapshot,
                observations = observations,
                startedAtEpochMillis = runStartedAt,
                durationMillis = elapsedSince(runStartedElapsed),
            )
        }

        var preferredAddress: String? = null
        var resolvedAddresses = emptyList<String>()
        var resolvedDnsDurationMillis: Long? = null
        val perSampleTcpTimeout = if (request.tcpAttempts > 1) {
            request.timeouts.tcpMillis.coerceAtMost(MULTI_SAMPLE_TCP_TIMEOUT_MILLIS)
        } else {
            request.timeouts.tcpMillis
        }
        val tcpStepBudget = (perSampleTcpTimeout + tcpSampleIntervalMillis + 100L) *
            (request.tcpAttempts + minOf(request.tcpAttempts, SECONDARY_FAMILY_MAX_ATTEMPTS)) + 500L

        val steps = listOf(
            ProbeStep(ProbeKind.DNS, request.timeouts.dnsMillis) {
                dnsPayload(request.target.normalizedHost())
            },
            ProbeStep(ProbeKind.TCP, tcpStepBudget.coerceAtMost(MAX_TCP_STEP_BUDGET_MILLIS)) {
                tcpPayload(request.target, resolvedAddresses, perSampleTcpTimeout, request.tcpAttempts)
            },
            ProbeStep(ProbeKind.TLS, request.timeouts.tlsMillis) {
                if (request.target.scheme == ProbeScheme.HTTP) {
                    StepPayload(
                        status = ProbeStatus.SKIPPED,
                        evidence = mapOf("reason" to "TLS is not used for an HTTP target"),
                    )
                } else {
                    tlsPayload(
                        target = request.target,
                        preferredAddress = preferredAddress,
                        connectTimeoutMillis = request.timeouts.tcpMillis,
                        tlsTimeoutMillis = request.timeouts.tlsMillis,
                    )
                }
            },
            ProbeStep(ProbeKind.HTTP, request.timeouts.httpMillis) {
                httpPayload(
                    target = request.target,
                    timeoutMillis = request.timeouts.httpMillis,
                    preferredAddress = preferredAddress,
                    resolvedDnsDurationMillis = resolvedDnsDurationMillis,
                    hasSystemProxy = !snapshot.proxyHost.isNullOrBlank(),
                )
            },
        )

        for (step in steps) {
            val observation = try {
                executeStep(
                    kind = step.kind,
                    target = request.displayTarget(step.kind),
                    timeoutMillis = step.timeoutMillis,
                    block = step.block,
                )
            } catch (cancelled: ProbeStepCancellation) {
                withContext(NonCancellable) {
                    onObservation(cancelled.observation)
                }
                throw cancelled
            }

            observations += observation
            if (step.kind == ProbeKind.DNS && observation.status == ProbeStatus.SUCCESS) {
                resolvedAddresses = observation.evidence["addresses"]
                    ?.split(',')
                    ?.map(String::trim)
                    .orEmpty()
                preferredAddress = resolvedAddresses.firstOrNull()
                resolvedDnsDurationMillis = if (isNumericAddress(request.target.normalizedHost())) {
                    0L
                } else {
                    observation.durationMillis
                }
            }
            if (step.kind == ProbeKind.TCP) {
                preferredAddress = observation.evidence["firstSuccessfulAddress"] ?: preferredAddress
            }
            onObservation(observation)
        }

        return ProbeRunResult(
            snapshot = snapshot,
            observations = observations,
            startedAtEpochMillis = runStartedAt,
            durationMillis = elapsedSince(runStartedElapsed),
        )
    }

    private suspend fun executeStep(
        kind: ProbeKind,
        target: String,
        timeoutMillis: Long,
        block: suspend () -> StepPayload,
    ): ProbeObservation {
        val startedAt = wallClock()
        val startedElapsed = elapsedClock()
        val boundedTimeout = timeoutMillis.coerceAtLeast(MIN_TIMEOUT_MILLIS)

        return try {
            val payload = withTimeout(boundedTimeout) { block() }
            ProbeObservation(
                kind = kind,
                status = payload.status,
                target = target,
                startedAtEpochMillis = startedAt,
                durationMillis = elapsedSince(startedElapsed),
                evidence = payload.evidence,
                rawEvidence = payload.rawEvidence,
                error = payload.error,
            )
        } catch (timeout: TimeoutCancellationException) {
            ProbeObservation(
                kind = kind,
                status = ProbeStatus.TIMEOUT,
                target = target,
                startedAtEpochMillis = startedAt,
                durationMillis = elapsedSince(startedElapsed),
                error = ProbeError(
                    code = "TIMEOUT",
                    message = "$kind exceeded the ${boundedTimeout} ms timeout",
                    causeType = timeout::class.java.simpleName,
                ),
            )
        } catch (cancelled: CancellationException) {
            val observation = ProbeObservation(
                kind = kind,
                status = ProbeStatus.CANCELLED,
                target = target,
                startedAtEpochMillis = startedAt,
                durationMillis = elapsedSince(startedElapsed),
                error = ProbeError(
                    code = "CANCELLED",
                    message = "$kind was cancelled",
                    causeType = cancelled::class.java.simpleName,
                ),
            )
            throw ProbeStepCancellation(observation, cancelled)
        } catch (error: Exception) {
            val mapped = error.toProbeError(kind)
            ProbeObservation(
                kind = kind,
                status = if (error is SocketTimeoutException) {
                    ProbeStatus.TIMEOUT
                } else {
                    ProbeStatus.FAILURE
                },
                target = target,
                startedAtEpochMillis = startedAt,
                durationMillis = elapsedSince(startedElapsed),
                evidence = error.probeEvidence(),
                error = mapped,
            )
        }
    }

    private suspend fun dnsPayload(host: String): StepPayload {
        val resolution = resolve(host)
        val addresses = resolution.addresses
            .mapNotNull(InetAddress::getHostAddress)
            .distinct()
        if (addresses.isEmpty()) throw UnknownHostException("No address returned for $host")

        val ipv4Count = addresses.count { !it.contains(':') }
        val ipv6Count = addresses.size - ipv4Count
        return StepPayload(
            status = ProbeStatus.SUCCESS,
            evidence = linkedMapOf(
                "addresses" to addresses.joinToString(", "),
                "addressCount" to addresses.size.toString(),
                "ipv4Count" to ipv4Count.toString(),
                "ipv6Count" to ipv6Count.toString(),
                "dnsRcodeAvailable" to resolution.rcodeAvailability.evidenceValue,
                "resolver" to resolution.resolver,
            ),
            rawEvidence = addresses.joinToString(separator = "\n"),
        )
    }

    private suspend fun resolve(host: String): DnsResolutionResult {
        if (isNumericAddress(host)) {
            return DnsResolutionResult(
                addresses = runInterruptible(Dispatchers.IO) { listOf(InetAddress.getByName(host)) },
                rcodeAvailability = DnsRcodeAvailability.NOT_APPLICABLE,
                resolver = "NumericAddress",
            )
        }
        val asciiHost = IDN.toASCII(host)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Api29DnsResolver.resolve(connectivityManager, asciiHost)
        } else {
            try {
                DnsResolutionResult(
                    addresses = runInterruptible(Dispatchers.IO) {
                        InetAddress.getAllByName(asciiHost).toList()
                    },
                    rcodeAvailability = DnsRcodeAvailability.UNAVAILABLE,
                    resolver = "InetAddressFallback",
                )
            } catch (error: UnknownHostException) {
                throw inetAddressFallbackFailure(asciiHost, error)
            }
        }
    }

    private suspend fun tcpPayload(
        target: ProbeTarget,
        resolvedAddresses: List<String>,
        timeoutMillis: Long,
        attempts: Int,
    ): StepPayload {
        val host = target.normalizedHost()
        val addresses = resolvedAddresses.ifEmpty { if (isNumericAddress(host)) listOf(host) else emptyList() }
        val ipv4 = addresses.firstOrNull { !it.contains(':') }
        val ipv6 = addresses.firstOrNull { it.contains(':') }
        val evidence = linkedMapOf(
            "ipv4Connections" to "unavailable",
            "ipv6Connections" to "unavailable",
            "tcpAttemptsPerAddress" to attempts.toString(),
        )
        var firstError: IOException? = null
        var firstSuccessfulAddress: String? = null
        var failed = false
        var primaryLatencySummary: LatencySummary? = null

        val targetsByFamily = listOf(
            "ipv4" to ipv4,
            "ipv6" to ipv6,
            "unresolved" to host.takeIf { addresses.isEmpty() },
        ).filter { it.second != null }

        targetsByFamily.forEachIndexed { familyIndex, (family, nullableAddress) ->
            val address = nullableAddress ?: return@forEachIndexed
            evidence["${family}Address"] = address
            val familyAttempts = if (familyIndex == 0) {
                attempts
            } else {
                minOf(attempts, SECONDARY_FAMILY_MAX_ATTEMPTS)
            }
            var successes = 0
            val samples = mutableListOf<LatencySample>()

            for (attemptIdx in 0 until familyAttempts) {
                if (attemptIdx > 0 && tcpSampleIntervalMillis > 0L) {
                    delay(tcpSampleIntervalMillis)
                }
                val attemptStarted = elapsedClock()
                val attemptOutcome = runTcpConnectOnce(address, target.effectivePort, timeoutMillis)
                val rttMillis = elapsedSince(attemptStarted)
                if (attemptOutcome.error == null) {
                    successes++
                    samples += LatencySample(
                        sequence = attemptIdx + 1,
                        success = true,
                        rttMillis = rttMillis,
                    )
                    if (firstSuccessfulAddress == null && attemptOutcome.remoteAddress != null) {
                        firstSuccessfulAddress = attemptOutcome.remoteAddress
                        evidence["remoteAddress"] = attemptOutcome.remoteAddress
                        evidence["remotePort"] = attemptOutcome.remotePort.toString()
                        evidence["localAddress"] = attemptOutcome.localAddress.orEmpty()
                        evidence["localPort"] = attemptOutcome.localPort.toString()
                    }
                } else {
                    failed = true
                    if (firstError == null) firstError = attemptOutcome.error
                    val code = attemptOutcome.error.probeErrorCode(ProbeKind.TCP)
                    evidence["${family}LastError"] = code
                    samples += LatencySample(
                        sequence = attemptIdx + 1,
                        success = false,
                        rttMillis = null,
                        errorCode = code,
                    )
                }
            }
            evidence["${family}Connections"] = "$successes/$familyAttempts"
            if (primaryLatencySummary == null || (primaryLatencySummary?.received == 0 && successes > 0)) {
                primaryLatencySummary = computeLatencySummary(
                    targetAddress = address,
                    addressFamily = family.uppercase(),
                    samples = samples,
                )
            }
        }

        primaryLatencySummary?.let { summary ->
            evidence.putAll(summary.toEvidenceMap())
        }
        firstSuccessfulAddress?.let { evidence["firstSuccessfulAddress"] = it }
        return StepPayload(
            status = when {
                !failed -> ProbeStatus.SUCCESS
                firstError is SocketTimeoutException -> ProbeStatus.TIMEOUT
                else -> ProbeStatus.FAILURE
            },
            evidence = evidence,
            rawEvidence = evidence.entries.joinToString("\n") { "${it.key}=${it.value}" },
            error = firstError?.toProbeError(ProbeKind.TCP),
        )
    }

    private suspend fun runTcpConnectOnce(
        address: String,
        port: Int,
        timeoutMillis: Long,
    ): TcpConnectOutcome = supervisorScope {
        val socket = Socket()
        val deferred = async(Dispatchers.IO) {
            try {
                socket.connect(InetSocketAddress(address, port), timeoutMillis.toIntTimeout())
                TcpConnectOutcome(
                    remoteAddress = socket.inetAddress.hostAddress,
                    remotePort = socket.port,
                    localAddress = socket.localAddress.hostAddress,
                    localPort = socket.localPort,
                    error = null,
                )
            } catch (error: IOException) {
                TcpConnectOutcome(error = error)
            } finally {
                runCatching { socket.close() }
            }
        }
        try {
            deferred.await()
        } catch (cancelled: CancellationException) {
            runCatching { socket.close() }
            deferred.cancel()
            throw cancelled
        }
    }

    private suspend fun tlsPayload(
        target: ProbeTarget,
        preferredAddress: String?,
        connectTimeoutMillis: Long,
        tlsTimeoutMillis: Long,
    ): StepPayload = runInterruptible(Dispatchers.IO) {
        val host = target.normalizedHost()
        val connectHost = preferredAddress ?: host
        Socket().use { plainSocket ->
            plainSocket.connect(
                InetSocketAddress(connectHost, target.effectivePort),
                connectTimeoutMillis.toIntTimeout(),
            )
            val factory = HttpsURLConnection.getDefaultSSLSocketFactory()
            (factory.createSocket(plainSocket, host, target.effectivePort, true) as SSLSocket).use { sslSocket ->
                sslSocket.soTimeout = tlsTimeoutMillis.toIntTimeout()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching {
                        val params = sslSocket.sslParameters
                        params.applicationProtocols = arrayOf("h2", "http/1.1")
                        sslSocket.sslParameters = params
                    }
                }
                sslSocket.startHandshake()
                val session = sslSocket.session
                val hostnameVerified = HttpsURLConnection.getDefaultHostnameVerifier()
                    .verify(host, session)
                val peerCertificates = session.peerCertificates.toList()
                val certificate = peerCertificates.firstOrNull() as? X509Certificate
                    ?: return@runInterruptible StepPayload(
                        status = ProbeStatus.FAILURE,
                        evidence = mapOf("hostnameVerified" to hostnameVerified.toString()),
                        error = ProbeError(
                            code = "PEER_CERTIFICATE_MISSING",
                            message = "TLS peer did not provide an X.509 certificate",
                        ),
                    )

                val alpnProtocol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching { sslSocket.applicationProtocol?.takeIf(String::isNotBlank) }.getOrNull()
                } else {
                    null
                }
                val now = Date()
                val validity = certificate.validityAt(now)
                val success = hostnameVerified && validity == CertificateValidity.VALID
                val inspection = TlsChainInspection.inspect(
                    protocol = session.protocol.orEmpty(),
                    cipherSuite = session.cipherSuite.orEmpty(),
                    alpnProtocol = alpnProtocol,
                    hostnameVerified = hostnameVerified,
                    peerCertificates = peerCertificates,
                    now = now,
                )

                val evidence = linkedMapOf(
                    "remoteAddress" to sslSocket.inetAddress.hostAddress.orEmpty(),
                    "remotePort" to sslSocket.port.toString(),
                    "protocol" to session.protocol.orEmpty(),
                    "cipherSuite" to session.cipherSuite.orEmpty(),
                    "hostnameVerified" to hostnameVerified.toString(),
                    "certificateValidity" to validity.name,
                    "subject" to certificate.subjectX500Principal.name,
                    "issuer" to certificate.issuerX500Principal.name,
                    "serialNumber" to certificate.serialNumber.toString(16),
                    "notBefore" to certificate.notBefore.toInstant().toString(),
                    "notAfter" to certificate.notAfter.toInstant().toString(),
                ).apply {
                    putAll(inspection.toEvidenceMap())
                }
                StepPayload(
                    status = if (success) ProbeStatus.SUCCESS else ProbeStatus.FAILURE,
                    evidence = evidence,
                    rawEvidence = evidence.entries
                        .filterNot { it.key == TlsChainInspection.KEY_TLS_CHAIN_JSON }
                        .joinToString("\n") { "${it.key}=${it.value}" },
                    error = when {
                        !hostnameVerified -> ProbeError(
                            code = "TLS_HOSTNAME_MISMATCH",
                            message = "Certificate does not match $host",
                        )
                        validity == CertificateValidity.EXPIRED -> ProbeError(
                            code = "TLS_CERTIFICATE_EXPIRED",
                            message = "Certificate expired at ${certificate.notAfter.toInstant()}",
                        )
                        validity == CertificateValidity.NOT_YET_VALID -> ProbeError(
                            code = "TLS_CERTIFICATE_NOT_YET_VALID",
                            message = "Certificate is valid from ${certificate.notBefore.toInstant()}",
                        )
                        else -> null
                    },
                )
            }
        }
    }

    private suspend fun httpPayload(
        target: ProbeTarget,
        timeoutMillis: Long,
        preferredAddress: String?,
        resolvedDnsDurationMillis: Long?,
        hasSystemProxy: Boolean,
    ): StepPayload = if (hasSystemProxy) {
        httpPayloadViaUrlConnection(target, timeoutMillis, resolvedDnsDurationMillis)
    } else {
        httpPayloadWithWaterfall(target, timeoutMillis, preferredAddress, resolvedDnsDurationMillis)
    }

    private suspend fun httpPayloadWithWaterfall(
        target: ProbeTarget,
        timeoutMillis: Long,
        preferredAddress: String?,
        resolvedDnsDurationMillis: Long?,
    ): StepPayload = withContext(Dispatchers.IO) {
        val deadline = elapsedClock() + timeoutMillis.coerceAtLeast(MIN_TIMEOUT_MILLIS)
        var currentUrl = target.toUrl()
        val redirectChain = mutableListOf<String>()
        val statusChain = mutableListOf<Int>()
        val visited = linkedSetOf<String>()
        var firstResponseMillis: Long? = null
        var firstHopWaterfall: RequestTimingWaterfall? = null

        while (true) {
            if (!visited.add(currentUrl.toExternalForm())) {
                return@withContext StepPayload(
                    status = ProbeStatus.FAILURE,
                    evidence = mapOf("redirectChain" to redirectChain.joinToString(" | ")),
                    error = ProbeError("HTTP_REDIRECT_LOOP", "Redirect loop detected at $currentUrl"),
                )
            }

            val remainingMillis = (deadline - elapsedClock()).coerceAtLeast(1L)
            val hopHost = currentUrl.host.removeSurrounding("[", "]")
            val hopIsHttps = currentUrl.protocol.equals("https", ignoreCase = true)
            val hopPort = currentUrl.port.takeIf { it > 0 } ?: if (hopIsHttps) 443 else 80

            // Stage 1: DNS
            val (connectIp, dnsMs) = if (
                redirectChain.isEmpty() &&
                preferredAddress != null &&
                hopHost.equals(target.normalizedHost(), ignoreCase = true)
            ) {
                preferredAddress to (resolvedDnsDurationMillis ?: 0L)
            } else if (isNumericAddress(hopHost)) {
                hopHost to 0L
            } else {
                val dnsStarted = elapsedClock()
                val resolved = resolve(hopHost).addresses.firstOrNull()?.hostAddress
                    ?: throw UnknownHostException("No address returned for $hopHost")
                resolved to elapsedSince(dnsStarted)
            }

            val hopStarted = elapsedClock()
            val hopResponse = executeSingleConnectionHttpHead(
                url = currentUrl,
                connectIp = connectIp,
                host = hopHost,
                port = hopPort,
                isHttps = hopIsHttps,
                timeoutMillis = remainingMillis,
            )
            if (firstResponseMillis == null) {
                firstResponseMillis = elapsedSince(hopStarted)
            }
            if (firstHopWaterfall == null) {
                val totalMs = dnsMs + hopResponse.tcpMs + (hopResponse.tlsMs ?: 0L) + hopResponse.ttfbMs
                firstHopWaterfall = RequestTimingWaterfall(
                    dnsMs = dnsMs,
                    tcpMs = hopResponse.tcpMs,
                    tlsMs = hopResponse.tlsMs,
                    ttfbMs = hopResponse.ttfbMs,
                    totalMs = totalMs,
                    viaProxy = false,
                )
            }

            val statusCode = hopResponse.statusCode
            statusChain += statusCode
            val responseMessage = hopResponse.reasonPhrase
            val contentType = hopResponse.contentType
            val location = hopResponse.location
            val shouldRedirect = target.followRedirects &&
                statusCode in REDIRECT_STATUS_CODES &&
                !location.isNullOrBlank()

            if (!shouldRedirect) {
                val finalWaterfall = firstHopWaterfall.copy(
                    redirected = redirectChain.isNotEmpty(),
                    redirectCount = redirectChain.size,
                )
                val evidence = linkedMapOf(
                    "statusCode" to statusCode.toString(),
                    "resultStatus" to httpResultStatus(statusCode),
                    "responseMessage" to responseMessage,
                    "redirected" to redirectChain.isNotEmpty().toString(),
                    "redirectCount" to redirectChain.size.toString(),
                    "redirectChain" to redirectChain.joinToString(" | "),
                    "statusChain" to statusChain.joinToString(" -> "),
                    "finalUrl" to currentUrl.toExternalForm(),
                    "firstResponseMillis" to firstResponseMillis.toString(),
                    "contentType" to contentType,
                ).apply {
                    putAll(finalWaterfall.toEvidenceMap())
                }
                return@withContext StepPayload(
                    status = if (statusCode >= 500) ProbeStatus.FAILURE else ProbeStatus.SUCCESS,
                    evidence = evidence,
                    rawEvidence = buildString {
                        appendLine("HTTP $statusCode $responseMessage")
                        redirectChain.forEach(::appendLine)
                        append("finalUrl=$currentUrl")
                    },
                )
            }

            val redirectError = validateRedirectTarget(
                target = target,
                currentUrl = currentUrl,
                statusCode = statusCode,
                location = location!!,
                redirectChain = redirectChain,
            )
            if (redirectError != null) return@withContext redirectError

            val nextUrl = URL(currentUrl, location)
            redirectChain += "$statusCode ${currentUrl.toExternalForm()} -> ${nextUrl.toExternalForm()}"
            currentUrl = nextUrl
        }
        @Suppress("UNREACHABLE_CODE")
        throw IllegalStateException("HTTP probe loop ended unexpectedly")
    }

    private suspend fun executeSingleConnectionHttpHead(
        url: URL,
        connectIp: String,
        host: String,
        port: Int,
        isHttps: Boolean,
        timeoutMillis: Long,
    ): SingleConnectionHttpResponse = supervisorScope {
        val plainSocket = Socket()
        var activeSocket: Socket = plainSocket
        val pending = async(Dispatchers.IO) {
            try {
                val deadline = elapsedClock() + timeoutMillis.coerceAtLeast(1L)

                // Stage 2: TCP
                val tcpStart = elapsedClock()
                plainSocket.connect(InetSocketAddress(connectIp, port), timeoutMillis.toIntTimeout())
                val tcpMs = elapsedSince(tcpStart)

                // Stage 3: TLS (HTTPS only)
                val tlsMs: Long?
                val ioSocket: Socket = if (isHttps) {
                    val remainingTls = (deadline - elapsedClock()).coerceAtLeast(1L)
                    val factory = HttpsURLConnection.getDefaultSSLSocketFactory()
                    val sslSocket = factory.createSocket(plainSocket, host, port, true) as SSLSocket
                    activeSocket = sslSocket
                    sslSocket.soTimeout = remainingTls.toIntTimeout()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        runCatching {
                            val params = sslSocket.sslParameters
                            params.applicationProtocols = arrayOf("http/1.1")
                            sslSocket.sslParameters = params
                        }
                    }
                    val tlsStart = elapsedClock()
                    sslSocket.startHandshake()
                    val verified = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, sslSocket.session)
                    if (!verified) {
                        throw SSLPeerUnverifiedException("Certificate does not match $host")
                    }
                    tlsMs = elapsedSince(tlsStart)
                    sslSocket
                } else {
                    tlsMs = null
                    plainSocket
                }

                val remainingRead = (deadline - elapsedClock()).coerceAtLeast(1L)
                ioSocket.soTimeout = remainingRead.toIntTimeout()

                // Stage 4: HTTP/1.1 HEAD & TTFB
                val requestPath = buildString {
                    val rawPath = url.path.orEmpty()
                    append(if (rawPath.isEmpty()) "/" else rawPath)
                    url.query?.takeIf(String::isNotEmpty)?.let { append('?').append(it) }
                }
                val defaultPort = if (isHttps) 443 else 80
                val formattedHost = if (host.contains(':')) "[$host]" else host
                val hostHeader = if (port == defaultPort) formattedHost else "$formattedHost:$port"
                val requestBytes = buildString {
                    append("HEAD ").append(requestPath).append(" HTTP/1.1\r\n")
                    append("Host: ").append(hostHeader).append("\r\n")
                    append("User-Agent: ").append(USER_AGENT).append("\r\n")
                    append("Accept: */*\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray(Charsets.US_ASCII)

                val out = ioSocket.getOutputStream()
                val ttfbStart = elapsedClock()
                out.write(requestBytes)
                out.flush()

                val input = BufferedInputStream(ioSocket.getInputStream())
                val firstByte = input.read()
                if (firstByte == -1) {
                    throw IOException("Connection closed before HTTP response")
                }
                val ttfbMs = elapsedSince(ttfbStart)

                val headerBlock = readHttpHeaderBlock(firstByte, input)
                val parsed = parseHttpHeadResponse(headerBlock)
                SingleConnectionHttpResponse(
                    statusCode = parsed.statusCode,
                    reasonPhrase = parsed.reasonPhrase,
                    contentType = parsed.contentType,
                    location = parsed.location,
                    tcpMs = tcpMs,
                    tlsMs = tlsMs,
                    ttfbMs = ttfbMs,
                )
            } finally {
                runCatching { activeSocket.close() }
                runCatching { plainSocket.close() }
            }
        }
        try {
            pending.await()
        } catch (cancelled: CancellationException) {
            runCatching { activeSocket.close() }
            runCatching { plainSocket.close() }
            pending.cancel()
            throw cancelled
        }
    }

    private fun readHttpHeaderBlock(firstByte: Int, input: BufferedInputStream): String {
        val buffer = ByteArrayOutputStream(512)
        buffer.write(firstByte)
        var prev3 = 0
        var prev2 = 0
        var prev1 = firstByte
        var count = 1
        while (count < MAX_HTTP_HEADER_BYTES) {
            val next = input.read()
            if (next == -1) break
            buffer.write(next)
            count++
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && next == '\n'.code) {
                break
            }
            if (prev1 == '\n'.code && next == '\n'.code) {
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = next
        }
        return buffer.toString(Charsets.ISO_8859_1.name())
    }

    private suspend fun httpPayloadViaUrlConnection(
        target: ProbeTarget,
        timeoutMillis: Long,
        resolvedDnsDurationMillis: Long?,
    ): StepPayload = withContext(Dispatchers.IO) {
        val deadline = elapsedClock() + timeoutMillis.coerceAtLeast(MIN_TIMEOUT_MILLIS)
        var currentUrl = target.toUrl()
        val redirectChain = mutableListOf<String>()
        val statusChain = mutableListOf<Int>()
        val visited = linkedSetOf<String>()
        var responseMessage: String
        var contentType: String
        var firstResponseMillis: Long? = null

        while (true) {
            if (!visited.add(currentUrl.toExternalForm())) {
                return@withContext StepPayload(
                    status = ProbeStatus.FAILURE,
                    evidence = mapOf("redirectChain" to redirectChain.joinToString(" | ")),
                    error = ProbeError("HTTP_REDIRECT_LOOP", "Redirect loop detected at $currentUrl"),
                )
            }

            val remainingMillis = (deadline - elapsedClock()).coerceAtLeast(1)
            val connection = currentUrl.openConnection() as? HttpURLConnection
                ?: throw IOException("Target is not an HTTP connection")
            val responseStarted = elapsedClock()
            try {
                connection.instanceFollowRedirects = false
                connection.requestMethod = "HEAD"
                connection.connectTimeout = remainingMillis.toIntTimeout()
                connection.readTimeout = remainingMillis.toIntTimeout()
                connection.setRequestProperty("User-Agent", USER_AGENT)
                val statusCode = connection.awaitResponseCode()
                if (firstResponseMillis == null) {
                    firstResponseMillis = elapsedSince(responseStarted)
                }
                statusChain += statusCode
                responseMessage = connection.responseMessage.orEmpty()
                contentType = connection.contentType.orEmpty()
                val location = connection.getHeaderField("Location")
                val shouldRedirect = target.followRedirects &&
                    statusCode in REDIRECT_STATUS_CODES &&
                    !location.isNullOrBlank()

                if (!shouldRedirect) {
                    val dnsMs = resolvedDnsDurationMillis ?: 0L
                    val respMs = firstResponseMillis
                    val waterfall = RequestTimingWaterfall(
                        dnsMs = dnsMs,
                        tcpMs = 0L,
                        tlsMs = if (target.scheme == ProbeScheme.HTTPS) 0L else null,
                        ttfbMs = respMs,
                        totalMs = dnsMs + respMs,
                        redirected = redirectChain.isNotEmpty(),
                        redirectCount = redirectChain.size,
                        viaProxy = true,
                    )
                    val evidence = linkedMapOf(
                        "statusCode" to statusCode.toString(),
                        "resultStatus" to httpResultStatus(statusCode),
                        "responseMessage" to responseMessage,
                        "redirected" to redirectChain.isNotEmpty().toString(),
                        "redirectCount" to redirectChain.size.toString(),
                        "redirectChain" to redirectChain.joinToString(" | "),
                        "statusChain" to statusChain.joinToString(" -> "),
                        "finalUrl" to currentUrl.toExternalForm(),
                        "firstResponseMillis" to firstResponseMillis.toString(),
                        "contentType" to contentType,
                    ).apply {
                        putAll(waterfall.toEvidenceMap())
                    }
                    return@withContext StepPayload(
                        status = if (statusCode >= 500) ProbeStatus.FAILURE else ProbeStatus.SUCCESS,
                        evidence = evidence,
                        rawEvidence = buildString {
                            appendLine("HTTP $statusCode $responseMessage")
                            redirectChain.forEach(::appendLine)
                            append("finalUrl=$currentUrl")
                        },
                    )
                }

                val redirectError = validateRedirectTarget(
                    target = target,
                    currentUrl = currentUrl,
                    statusCode = statusCode,
                    location = location!!,
                    redirectChain = redirectChain,
                )
                if (redirectError != null) return@withContext redirectError

                val nextUrl = URL(currentUrl, location)
                redirectChain += "$statusCode ${currentUrl.toExternalForm()} -> ${nextUrl.toExternalForm()}"
                currentUrl = nextUrl
            } finally {
                connection.disconnect()
            }
        }
        @Suppress("UNREACHABLE_CODE")
        throw IllegalStateException("HTTP probe loop ended unexpectedly")
    }

    private fun validateRedirectTarget(
        target: ProbeTarget,
        currentUrl: URL,
        statusCode: Int,
        location: String,
        redirectChain: List<String>,
    ): StepPayload? {
        val nextUrl = URL(currentUrl, location)
        if (nextUrl.protocol != "http" && nextUrl.protocol != "https") {
            return StepPayload(
                status = ProbeStatus.FAILURE,
                evidence = mapOf(
                    "statusCode" to statusCode.toString(),
                    "location" to location,
                ),
                error = ProbeError(
                    "HTTP_UNSUPPORTED_REDIRECT",
                    "Redirect uses unsupported scheme: ${nextUrl.protocol}",
                ),
            )
        }
        if (target.scheme == ProbeScheme.HTTPS && nextUrl.protocol == "http") {
            return StepPayload(
                status = ProbeStatus.FAILURE,
                evidence = mapOf(
                    "statusCode" to statusCode.toString(),
                    "location" to location,
                    "redirectChain" to redirectChain.joinToString(" | "),
                    "blockedRedirectUrl" to nextUrl.toExternalForm(),
                ),
                error = ProbeError(
                    "HTTP_DOWNGRADE_REDIRECT_BLOCKED",
                    "HTTPS target redirect to cleartext HTTP was not followed",
                ),
            )
        }
        if (!isSameRedirectHost(target.normalizedHost(), nextUrl.host)) {
            return StepPayload(
                status = ProbeStatus.FAILURE,
                evidence = mapOf(
                    "statusCode" to statusCode.toString(),
                    "location" to location,
                    "redirectChain" to redirectChain.joinToString(" | "),
                    "blockedRedirectUrl" to nextUrl.toExternalForm(),
                ),
                error = ProbeError(
                    "HTTP_CROSS_HOST_REDIRECT_BLOCKED",
                    "Redirect to a different host was not followed: ${nextUrl.host}",
                ),
            )
        }
        if (redirectChain.size >= target.maxRedirects) {
            return StepPayload(
                status = ProbeStatus.FAILURE,
                evidence = mapOf(
                    "statusCode" to statusCode.toString(),
                    "location" to location,
                    "redirectChain" to redirectChain.joinToString(" | "),
                    "redirectLimit" to target.maxRedirects.toString(),
                ),
                error = ProbeError(
                    "HTTP_REDIRECT_LIMIT_REACHED",
                    "Same-host redirect limit (${target.maxRedirects}) reached",
                ),
            )
        }
        return null
    }

    /**
     * HttpURLConnection does not reliably react to Thread.interrupt() while waiting for
     * response headers. Disconnect it explicitly when the owning coroutine is cancelled.
     */
    private suspend fun HttpURLConnection.awaitResponseCode(): Int = supervisorScope {
        val pendingResponse = async(Dispatchers.IO) { responseCode }
        try {
            pendingResponse.await()
        } catch (cancelled: CancellationException) {
            disconnect()
            pendingResponse.cancel()
            throw cancelled
        }
    }

    private fun validate(request: ProbeRequest): String? {
        val host = request.target.normalizedHost()
        return when {
            host.isEmpty() -> "Host is required"
            host.contains("://") || host.any(Char::isWhitespace) || host.contains('/') ->
                "Host must not include a scheme, path, or whitespace"
            request.target.effectivePort !in 1..65_535 -> "Port must be between 1 and 65535"
            request.target.maxRedirects !in 0..10 -> "maxRedirects must be between 0 and 10"
            request.tcpAttempts !in 1..MAX_TCP_ATTEMPTS -> "TCP attempts must be between 1 and $MAX_TCP_ATTEMPTS"
            request.target.path.contains('#') -> "HTTP path must not contain a URL fragment"
            listOf(
                request.timeouts.dnsMillis,
                request.timeouts.tcpMillis,
                request.timeouts.tlsMillis,
                request.timeouts.httpMillis,
            ).any { it <= 0 } -> "Probe timeouts must be positive"
            else -> null
        }
    }

    private fun ProbeRequest.displayTarget(kind: ProbeKind): String = when (kind) {
        ProbeKind.DNS -> target.normalizedHost()
        ProbeKind.TCP, ProbeKind.TLS -> "${target.normalizedHost()}:${target.effectivePort}"
        ProbeKind.HTTP -> runCatching { target.toUrl().toExternalForm() }.getOrElse {
            "${target.scheme.value}://${target.normalizedHost()}:${target.effectivePort}${target.normalizedPath()}"
        }
    }

    private fun ProbeTarget.toUrl(): URL {
        val normalizedHost = normalizedHost()
        val pathWithQuery = normalizedPath()
        val queryIndex = pathWithQuery.indexOf('?')
        val uriPath = if (queryIndex >= 0) pathWithQuery.substring(0, queryIndex) else pathWithQuery
        val query = if (queryIndex >= 0) pathWithQuery.substring(queryIndex + 1) else null
        return URI(scheme.value, null, normalizedHost, effectivePort, uriPath, query, null).toURL()
    }

    private fun failedObservation(
        kind: ProbeKind,
        target: String,
        code: String,
        message: String,
    ) = ProbeObservation(
        kind = kind,
        status = ProbeStatus.FAILURE,
        target = target,
        startedAtEpochMillis = wallClock(),
        durationMillis = 0,
        error = ProbeError(code, message),
    )

    private fun Throwable.toProbeError(kind: ProbeKind): ProbeError {
        return ProbeError(
            code = probeErrorCode(kind),
            message = message?.takeIf { it.isNotBlank() } ?: "$kind failed",
            causeType = this::class.java.name,
        )
    }

    private fun Throwable.probeEvidence(): Map<String, String> =
        generateSequence(this) { it.cause }
            .filterIsInstance<DnsResolutionException>()
            .firstOrNull()
            ?.evidence
            .orEmpty()

    private fun X509Certificate.validityAt(now: Date): CertificateValidity = try {
        checkValidity(now)
        CertificateValidity.VALID
    } catch (_: CertificateExpiredException) {
        CertificateValidity.EXPIRED
    } catch (_: CertificateNotYetValidException) {
        CertificateValidity.NOT_YET_VALID
    }

    private fun isNumericAddress(host: String): Boolean {
        if (host.contains(':')) return true
        val parts = host.split('.')
        return parts.size == 4 && parts.all { part ->
            part.isNotEmpty() && part.all(Char::isDigit) && part.toIntOrNull() in 0..255
        }
    }

    private fun Long.toIntTimeout(): Int = coerceIn(1, Int.MAX_VALUE.toLong()).toInt()

    private fun elapsedSince(startedAt: Long): Long = (elapsedClock() - startedAt).coerceAtLeast(0)

    private data class ProbeStep(
        val kind: ProbeKind,
        val timeoutMillis: Long,
        val block: suspend () -> StepPayload,
    )

    private data class StepPayload(
        val status: ProbeStatus,
        val evidence: Map<String, String> = emptyMap(),
        val rawEvidence: String? = null,
        val error: ProbeError? = null,
    )

    private data class TcpConnectOutcome(
        val remoteAddress: String? = null,
        val remotePort: Int = 0,
        val localAddress: String? = null,
        val localPort: Int = 0,
        val error: IOException? = null,
    )

    private data class SingleConnectionHttpResponse(
        val statusCode: Int,
        val reasonPhrase: String,
        val contentType: String,
        val location: String?,
        val tcpMs: Long,
        val tlsMs: Long?,
        val ttfbMs: Long,
    )

    private enum class CertificateValidity {
        VALID,
        EXPIRED,
        NOT_YET_VALID,
    }

    private class ProbeStepCancellation(
        val observation: ProbeObservation,
        cause: CancellationException,
    ) : CancellationException(cause.message) {
        init {
            initCause(cause)
        }
    }

    companion object {
        const val MAX_TCP_ATTEMPTS = 10
        private const val MIN_TIMEOUT_MILLIS = 100L
        private const val DEFAULT_TCP_SAMPLE_INTERVAL_MILLIS = 150L
        private const val MULTI_SAMPLE_TCP_TIMEOUT_MILLIS = 2_500L
        private const val SECONDARY_FAMILY_MAX_ATTEMPTS = 3
        private const val MAX_TCP_STEP_BUDGET_MILLIS = 45_000L
        private const val MAX_HTTP_HEADER_BYTES = 32_768
        private const val USER_AGENT = "NetSage/0.3 local probe"
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
    }
}

internal data class ParsedHttpHeadResponse(
    val statusCode: Int,
    val reasonPhrase: String,
    val contentType: String,
    val location: String?,
)

internal fun parseHttpHeadResponse(rawHeaderBlock: String): ParsedHttpHeadResponse {
    val lines = rawHeaderBlock.replace("\r\n", "\n").split('\n')
    val statusLine = lines.firstOrNull { it.isNotBlank() }
        ?: throw IOException("Empty HTTP status line")
    val parts = statusLine.trim().split(' ', limit = 3)
    val statusCode = parts.getOrNull(1)?.toIntOrNull()
        ?: throw IOException("Malformed HTTP status line: $statusLine")
    val reasonPhrase = parts.getOrNull(2).orEmpty().trim()
    var contentType = ""
    var location: String? = null
    for (line in lines.drop(1)) {
        if (line.isBlank()) break
        val colon = line.indexOf(':')
        if (colon <= 0) continue
        val name = line.substring(0, colon).trim()
        val value = line.substring(colon + 1).trim()
        when {
            name.equals("Content-Type", ignoreCase = true) && contentType.isEmpty() -> contentType = value
            name.equals("Location", ignoreCase = true) && location == null -> location = value
        }
    }
    return ParsedHttpHeadResponse(
        statusCode = statusCode,
        reasonPhrase = reasonPhrase,
        contentType = contentType,
        location = location,
    )
}

/** Kept separate from runtime [ProbeStatus], which has no warning variant. */
internal fun httpResultStatus(statusCode: Int): String = when (statusCode) {
    in 400..499 -> "WARNING"
    in 500..599 -> "FAILED"
    else -> "SUCCESS"
}

/** Redirects are deliberately limited to the host the user entered. */
internal fun isSameRedirectHost(requestedHost: String, redirectHost: String): Boolean =
    canonicalRedirectHost(requestedHost) == canonicalRedirectHost(redirectHost)

internal fun Throwable.probeErrorCode(kind: ProbeKind): String {
    val causes = generateSequence(this) { it.cause }.toList()
    return when {
        causes.any { it is CertificateExpiredException } -> "TLS_CERTIFICATE_EXPIRED"
        causes.any { it is CertificateNotYetValidException } -> "TLS_CERTIFICATE_NOT_YET_VALID"
        causes.any(::isTlsChainFailure) -> "TLS_CHAIN_ERROR"
        causes.filterIsInstance<DnsResolutionException>().firstOrNull() != null ->
            causes.filterIsInstance<DnsResolutionException>().first().code
        this is UnknownHostException -> "DNS_LOOKUP_FAILED"
        this is SocketTimeoutException -> "SOCKET_TIMEOUT"
        this is ConnectException -> "CONNECTION_REFUSED"
        this is SSLPeerUnverifiedException -> "TLS_PEER_UNVERIFIED"
        this is SSLHandshakeException -> "TLS_HANDSHAKE_FAILED"
        this is SecurityException -> "PERMISSION_DENIED"
        this is IllegalArgumentException -> "INVALID_TARGET"
        this is IOException -> "IO_ERROR"
        else -> "${kind.name}_FAILED"
    }
}

/** Detects certificate-path failures even when a TLS implementation wraps them in handshake errors. */
internal fun isTlsChainFailure(error: Throwable): Boolean = when (error) {
    is CertPathValidatorException,
    is CertificateException -> true
    else -> error.message
        ?.lowercase()
        ?.let { message -> TLS_CHAIN_ERROR_MARKERS.any(message::contains) }
        ?: false
}

private val TLS_CHAIN_ERROR_MARKERS = listOf(
    "trust anchor",
    "unable to find valid certification path",
    "certificate path",
    "unable to get local issuer certificate",
    "unknown ca",
    "certificate chain",
    "trust manager",
)

private fun canonicalRedirectHost(host: String): String = IDN.toASCII(host.trim().removeSuffix("."))
    .lowercase()
