package com.duro.kukie.cluster.infrastructure

import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import java.time.Duration

/**
 * 클라우드 셸 한 줄 연결 코드를 Redis 에 두는 공통 부분(AWS·OKE 가 함께 쓴다). 접두사([prefix])마다
 * - 코드 해시마다 Redis 해시 하나(`<prefix><해시>`)에 칸들을 두고,
 * - 코드를 만든 쪽(owner, 예: `connection:<연결>`)마다 지금 코드의 해시(`<prefix><owner>`)를 두어 다시 만들면 앞 코드를 지우고,
 * - 연결을 마치려 한 횟수(`<prefix>attempts:<해시>`)를 센다.
 * 모두 코드와 같이 만료된다.
 */
class RedisInstallCodeStore(
    private val redisTemplate: StringRedisTemplate,
    private val prefix: String,
) {

    /** 이 owner 가 먼저 발급한 코드가 있으면 지우고 새 코드로 바꾼다. */
    fun replace(codeHash: String, owner: String, fields: Map<String, String>, ttl: Duration) {
        redisTemplate.opsForHash<String, String>().putAll(codeKey(codeHash), fields)
        redisTemplate.expire(codeKey(codeHash), ttl)
        // 앞서 발급한 코드는 더 쓰지 못하게 지운다
        val previous = redisTemplate.opsForValue().getAndSet(ownerKey(owner), codeHash)
        redisTemplate.expire(ownerKey(owner), ttl)
        if (previous != null && previous != codeHash) redisTemplate.delete(listOf(codeKey(previous), attemptKey(previous)))
    }

    /** 없거나 만료됐으면 null. 읽어도 지우지 않는다. */
    fun find(codeHash: String): Map<String, String>? =
        redisTemplate.opsForHash<String, String>().entries(codeKey(codeHash)).ifEmpty { null }

    fun delete(codeHash: String, owner: String) {
        redisTemplate.delete(listOf(codeKey(codeHash), attemptKey(codeHash)))
        // 그사이 새 코드를 발급했으면 그 코드의 owner 표시는 남긴다
        redisTemplate.execute(DELETE_IF_SAME, listOf(ownerKey(owner)), codeHash)
    }

    fun countAttempt(codeHash: String, ttl: Duration): Long =
        redisTemplate.execute(COUNT, listOf(attemptKey(codeHash)), ttl.seconds.toString()) ?: Long.MAX_VALUE

    private fun codeKey(codeHash: String) = "$prefix$codeHash"

    private fun attemptKey(codeHash: String) = "${prefix}attempts:$codeHash"

    private fun ownerKey(owner: String) = "$prefix$owner"

    private companion object {
        // 첫 시도가 창을 연다. 셈과 만료를 한 번에 해서, 만료가 빠진 키가 영구히 남지 않는다
        val COUNT = RedisScript.of<Long>(
            """
            local count = redis.call('INCR', KEYS[1])
            if count == 1 or redis.call('TTL', KEYS[1]) < 0 then redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1])) end
            return count
            """.trimIndent(),
            Long::class.java,
        )

        val DELETE_IF_SAME = RedisScript.of<Long>(
            """
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """.trimIndent(),
            Long::class.java,
        )
    }
}
