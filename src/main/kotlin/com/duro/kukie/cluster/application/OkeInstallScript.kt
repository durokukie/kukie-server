package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.OkeInstallOptions
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Component

/**
 * OCI Cloud Shell 이 `bash <(curl …)` 로 돌릴 스크립트(resources/oke/kukie-oke-install.sh)를 채운다. 넣는 값은 이 코드의
 * 공개 API 주소와 고른 권한·namespace 뿐이다(비밀 값 없음). 모두 작은따옴표 안에 들어가므로 셸이 특별히 읽는 글자가 없는지
 * 다시 확인한다.
 */
@Component
class OkeInstallScript {

    private val template: String = ClassPathResource(TEMPLATE).inputStream.use { it.readAllBytes().decodeToString() }

    /** [installUrl] 은 `<web>/api/oke/install/<code>` 다. 스크립트가 끝에 `/complete` 를 붙여 부른다. */
    fun render(installUrl: String, options: OkeInstallOptions): String {
        require(SAFE_URL.matches(installUrl)) { "스크립트에 넣을 수 없는 주소입니다: $installUrl" }
        val values = mapOf(
            "INSTALL_URL" to installUrl,
            "ACCESS_LEVEL" to options.accessLevel.value,
            "NAMESPACES" to options.namespaces.joinToString(" "),
            "DEFAULT_NAMESPACE" to options.defaultNamespace,
        )
        values.forEach { (key, value) -> require(SAFE_VALUE.matches(value)) { "스크립트에 넣을 수 없는 값입니다: $key" } }
        val rendered = values.entries.fold(template) { script, (key, value) -> script.replace("{{$key}}", value) }
        check(!PLACEHOLDER.containsMatchIn(rendered)) { "채우지 않은 칸이 남았습니다" }
        return rendered
    }

    companion object {
        private const val TEMPLATE = "oke/kukie-oke-install.sh"
        private val SAFE_URL = Regex("^https?://[A-Za-z0-9.:_/-]+$")
        private val SAFE_VALUE = Regex("^[A-Za-z0-9.:_/ -]*$")
        private val PLACEHOLDER = Regex("\\{\\{[A-Z_]+}}")

        /** 웹 앱 주소의 /api 아래를 접두사를 떼고 이 서버로 넘긴다(Caddy). 스크립트·명령이 부를 공개 API 주소다. */
        fun installUrl(webAppUrl: String, code: String): String = "${webAppUrl.trimEnd('/')}/api/oke/install/$code"

        /** 스크립트 대신 줄 실패 스크립트. 셸이 그대로 돌려 [message] 를 찍고 실패로 끝난다. */
        fun failure(message: String): String =
            "printf '%s\\n' '${message.replace("'", "'\\''")}' >&2\nexit 1\n"
    }
}
