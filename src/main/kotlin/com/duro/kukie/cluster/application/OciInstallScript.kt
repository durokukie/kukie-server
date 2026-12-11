package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.oidc.KukieOidcIssuer
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * OCI Cloud Shell 이 `bash <(curl …)` 로 돌릴 Oracle 계정 연결·지우기 스크립트(resources/oci/)를 채운다. 넣는 값은 공개 API 주소,
 * 고객 테넌시에 만들 이름, 팀 발급자·sub, 공개 키를 얻을 곳뿐이다(비밀 값 없음). 모두 작은따옴표 안에 들어가므로 셸이 특별히 읽는
 * 글자가 없는지 다시 확인한다.
 */
@Component
class OciInstallScript(
    private val kukieOidcIssuer: KukieOidcIssuer,
) {

    private val installTemplate = read(INSTALL_TEMPLATE)
    private val uninstallTemplate = read(UNINSTALL_TEMPLATE)

    /** [installUrl] 은 `<web>/api/oci/install/<code>` 다. 스크립트가 끝에 `/complete` 를 붙여 부른다. */
    fun install(installUrl: String, teamId: UUID): String {
        require(SAFE_URL.matches(installUrl)) { "스크립트에 넣을 수 없는 주소입니다: $installUrl" }
        val issuer = kukieOidcIssuer.issuer(teamId)
        val certificate = kukieOidcIssuer.ociPublicCertificate
        return fill(
            installTemplate,
            mapOf(
                "INSTALL_URL" to installUrl,
                "NAME" to OciConnections.resourceName(teamId),
                "ISSUER" to issuer,
                "SUBJECT" to kukieOidcIssuer.subject(teamId),
                "KEY_MODE" to if (certificate != null) "certificate" else "jwks",
                "JWKS_URL" to "$issuer/${KukieOidcIssuer.JWKS_PATH}",
                "PUBLIC_CERTIFICATE" to certificate.orEmpty(),
            ),
        )
    }

    fun uninstall(name: String): String {
        require(NAME.matches(name)) { "Kukie 가 만든 이름이 아닙니다: $name" }
        return fill(uninstallTemplate, mapOf("NAME" to name))
    }

    private fun fill(template: String, values: Map<String, String>): String {
        values.forEach { (key, value) -> require(SAFE_VALUE.matches(value)) { "스크립트에 넣을 수 없는 값입니다: $key" } }
        val rendered = values.entries.fold(template) { script, (key, value) -> script.replace("{{$key}}", value) }
        check(!PLACEHOLDER.containsMatchIn(rendered)) { "채우지 않은 칸이 남았습니다" }
        return rendered
    }

    private fun read(path: String): String = ClassPathResource(path).inputStream.use { it.readAllBytes().decodeToString() }

    companion object {
        private const val INSTALL_TEMPLATE = "oci/kukie-oci-install.sh"
        private const val UNINSTALL_TEMPLATE = "oci/kukie-oci-uninstall.sh"
        private val SAFE_URL = Regex("^https?://[A-Za-z0-9.:_/-]+$")
        // base64 인증서(+ / =)와 sub(:) 가 들어간다
        private val SAFE_VALUE = Regex("^[A-Za-z0-9.:_/+= -]*$")
        private val PLACEHOLDER = Regex("\\{\\{[A-Z_]+}}")
        val NAME = Regex("^kukie-[0-9a-f]{12}$")

        fun installUrl(webAppUrl: String, code: String): String = "${webAppUrl.trimEnd('/')}/api/oci/install/$code"

        fun uninstallCommand(webAppUrl: String, name: String): String =
            "bash <(curl -sS '${webAppUrl.trimEnd('/')}/api/oci/uninstall/$name/script')"
    }
}
