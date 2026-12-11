package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.OkeInstallOptions
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class OkeInstallScriptTest {

    private val script = OkeInstallScript()

    @Test
    fun `고른 값과 주소를 칸에 채우고 bash 로 읽힌다`() {
        val url = OkeInstallScript.installUrl("https://dev.durokukie.com/", "abc_-DEF")

        val rendered = script.render(url, OkeInstallOptions(AccessLevel.LIMITED, listOf("web", "api"), "web"))

        url shouldBe "https://dev.durokukie.com/api/oke/install/abc_-DEF"
        rendered shouldContain "KUKIE_INSTALL_URL='https://dev.durokukie.com/api/oke/install/abc_-DEF'\n"
        rendered shouldContain "ACCESS_LEVEL='limited'\n"
        rendered shouldContain "NAMESPACES='web api'\n"
        rendered shouldContain "DEFAULT_NS='web'\n"
        rendered shouldNotContain "{{"
        bash("-n", rendered).first shouldBe 0
    }

    @Test
    fun `전체 권한이면 namespace 칸은 비어 있다`() {
        val rendered = script.render("http://localhost:5173/api/oke/install/x", OkeInstallOptions(AccessLevel.FULL, emptyList(), "default"))

        rendered shouldContain "ACCESS_LEVEL='full'\n"
        rendered shouldContain "NAMESPACES=''\n"
        rendered shouldContain "DEFAULT_NS='default'\n"
    }

    @Test
    fun `셸이 특별히 읽는 글자가 든 주소는 넣지 않는다`() {
        for (url in listOf("https://a.com/'; rm -rf ~; '", "https://a.com/\$(id)", "ftp://a.com", "https://a.com/x y")) {
            shouldThrow<IllegalArgumentException> { script.render(url, OkeInstallOptions(AccessLevel.FULL, emptyList(), "default")) }
        }
    }

    @Test
    fun `실패 스크립트는 작은따옴표가 든 문구도 그대로 찍고 1 로 끝난다`() {
        val (exit, output) = bash("-c", OkeInstallScript.failure("Kukie: it's \$HOME `id` (X)"))

        exit shouldBe 1
        output shouldBe "Kukie: it's \$HOME `id` (X)\n"
    }

    private fun bash(flag: String, script: String): Pair<Int, String> {
        val file = Files.createTempFile("kukie-oke", ".sh")
        try {
            Files.writeString(file, script)
            val args = if (flag == "-n") listOf("bash", "-n", file.toString()) else listOf("bash", file.toString())
            val process = ProcessBuilder(args).redirectErrorStream(true).start()
            check(process.waitFor(30, TimeUnit.SECONDS))
            return process.exitValue() to process.inputStream.readAllBytes().decodeToString()
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
