package com.duro.kukie.cluster.application

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldMatch
import org.junit.jupiter.api.Test

class AwsInstallCodesTest {

    @Test
    fun `코드는 셸에서 따옴표 없이 쓸 수 있는 256비트 난수다`() {
        val codes = (1..100).map { AwsInstallCodes.newCode() }

        codes.forEach { it shouldMatch Regex("^[A-Za-z0-9_-]{43}$") }
        codes.toSet() shouldHaveSize 100
    }

    @Test
    fun `해시는 같은 코드에 같고 원문을 담지 않는다`() {
        val code = AwsInstallCodes.newCode()

        AwsInstallCodes.hash(code) shouldBe AwsInstallCodes.hash(code)
        AwsInstallCodes.hash(code) shouldMatch Regex("^[0-9a-f]{64}$")
        AwsInstallCodes.hash(code) shouldNotBe AwsInstallCodes.hash(AwsInstallCodes.newCode())
    }
}
