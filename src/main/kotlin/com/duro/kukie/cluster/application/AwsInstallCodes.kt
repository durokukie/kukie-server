package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.AwsInstallCodeRepository
import com.duro.kukie.cluster.domain.AwsInstallTicket
import com.duro.kukie.cluster.exception.AwsInstallCodeNotFoundException
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import java.util.HexFormat

/**
 * CloudShell 한 줄 연결 코드. 256비트 난수를 base64url 로 적어 셸에서 따옴표 없이 쓸 수 있고, 저장소에는 SHA-256 해시만 둔다.
 */
object AwsInstallCodes {

    /** 코드가 살아 있는 시간. CloudShell 을 열고 스택이 만들어질 때까지 넉넉히 둔다. */
    val TTL: Duration = Duration.ofHours(1)

    /** 한 코드로 연결을 마치려 할 수 있는 횟수. 셸의 재시도(역할이 퍼질 때까지)를 몇 번 돌려도 남게 둔다. */
    const val MAX_ATTEMPTS = 60L

    private const val CODE_BYTES = 32
    private val CODE = Regex("^[A-Za-z0-9_-]{43}$")
    private val random = SecureRandom()

    fun newCode(): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(CODE_BYTES).also(random::nextBytes))

    fun hash(code: String): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.toByteArray(Charsets.US_ASCII)))

    /** 모양이 틀렸거나, 없거나, 만료된 코드는 모두 AwsInstallCodeNotFoundException 이다. */
    fun AwsInstallCodeRepository.findOrThrow(code: String): AwsInstallTicket {
        if (!CODE.matches(code)) throw AwsInstallCodeNotFoundException()
        return find(hash(code)) ?: throw AwsInstallCodeNotFoundException()
    }
}
