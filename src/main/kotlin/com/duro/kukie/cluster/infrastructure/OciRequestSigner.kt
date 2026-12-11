package com.duro.kukie.cluster.infrastructure

import java.net.URI
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

/**
 * OCI API 요청 서명(HTTP Signatures, rsa-sha256). OCI SDK 의 SecurityTokenSigner 와 같다: keyId 는 `ST$<세션 토큰>`,
 * 본문 없는 요청은 `date (request-target) host`, 본문 있는 요청(POST·PUT·PATCH)은 거기에 `content-length content-type x-content-sha256` 을 더한다.
 */
object OciRequestSigner {

    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).withZone(ZoneOffset.UTC)
    private val GENERIC_HEADERS = listOf("date", "(request-target)", "host")
    private val BODY_HEADERS = listOf("content-length", "content-type", "x-content-sha256")

    fun date(now: Instant): String = DATE.format(now)

    /**
     * 요청에 붙일 헤더(date, authorization, 본문이 있으면 content-type·x-content-sha256). host·content-length 는 HTTP 클라이언트가 같은 값으로 붙인다.
     */
    fun sign(
        sessionToken: String,
        key: PrivateKey,
        method: String,
        uri: URI,
        now: Instant,
        body: ByteArray? = null,
        contentType: String = JSON,
    ): Map<String, String> {
        val values = linkedMapOf(
            "date" to date(now),
            "(request-target)" to "${method.lowercase()} ${requestTarget(uri)}",
            "host" to uri.rawAuthority,
        )
        val names = if (body != null) {
            values["content-length"] = body.size.toString()
            values["content-type"] = contentType
            values["x-content-sha256"] = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(body))
            GENERIC_HEADERS + BODY_HEADERS
        } else {
            GENERIC_HEADERS
        }
        val authorization = authorization(sessionToken, key, names, values)
        return buildMap {
            put("date", values.getValue("date"))
            put("authorization", authorization)
            if (body != null) {
                put("content-type", contentType)
                put("x-content-sha256", values.getValue("x-content-sha256"))
            }
        }
    }

    fun signingString(names: List<String>, values: Map<String, String>): String =
        names.joinToString("\n") { "$it: ${values.getValue(it)}" }

    private fun authorization(sessionToken: String, key: PrivateKey, names: List<String>, values: Map<String, String>): String {
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(key)
            update(signingString(names, values).toByteArray(Charsets.US_ASCII))
            Base64.getEncoder().encodeToString(sign())
        }
        return "Signature algorithm=\"rsa-sha256\",headers=\"${names.joinToString(" ")}\",keyId=\"ST\$$sessionToken\"," +
            "signature=\"$signature\",version=\"1\""
    }

    private fun requestTarget(uri: URI): String = uri.rawPath.ifEmpty { "/" } + (uri.rawQuery?.let { "?$it" } ?: "")

    const val JSON = "application/json"
}
