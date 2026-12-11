package com.duro.kukie.cluster.application

/**
 * kukie-infra 의 CloudFormation 템플릿(kukie-access-v7.yaml)에 팀 값을 파라미터 기본값으로 채운다.
 * 템플릿에는 !Sub 같은 태그가 있어 YAML 로 읽고 다시 쓰지 않고, 최상위 Parameters 안의 그 파라미터 블록에서
 * `Default:` 줄만 바꾸거나(없으면 `Type:` 줄 뒤에) 넣는다. 나머지 글자는 그대로다.
 *
 * 템플릿 쪽 약속: 파라미터는 두 칸, 그 속성은 네 칸 들여쓰기이고 이름은 [ISSUER_URL]·[SUBJECT]·[EXTERNAL_ID] 다.
 * 고객이 고른 값(권한 레벨·네임스페이스·GPU)은 [ACCESS_LEVEL]·[ALLOWED_NAMESPACES]·[GPU_NODE_CONTROL]·[GPU_CLUSTER_PATTERN] 이다.
 */
object AwsAccessTemplate {

    const val ISSUER_URL = "KukieIssuerUrl"
    const val SUBJECT = "KukieSubject"
    const val EXTERNAL_ID = "ExternalId"
    const val ACCESS_LEVEL = "AccessLevel"
    const val ALLOWED_NAMESPACES = "AllowedNamespaces"
    const val GPU_NODE_CONTROL = "GpuNodeControl"
    const val GPU_CLUSTER_PATTERN = "GpuClusterPattern"

    private val PARAMETER = Regex("^  ([A-Za-z0-9]+):\\s*(#.*)?$")
    private val PROPERTY = Regex("^    ([A-Za-z]+):.*$")
    // 큰따옴표 안에 넣으므로 " 와 \ 와 줄바꿈만 막으면 되지만, 템플릿 값에 필요한 글자만 받는다.
    // * 와 ? 는 AllowedNamespaces·GpuClusterPattern 패턴에 쓰이고, 빈 값은 GpuClusterPattern 의 "적지 않음"이다
    private val SAFE_VALUE = Regex("^[A-Za-z0-9:/._*?-]*$")

    /** 파라미터가 템플릿에 없거나 값에 YAML 을 깰 글자가 있으면 IllegalArgumentException. */
    fun fill(template: String, defaults: Map<String, String>): String {
        defaults.forEach { (name, value) -> require(SAFE_VALUE.matches(value)) { "$name 값에 쓸 수 없는 글자가 있다" } }
        val lines = template.lines().toMutableList()
        val parametersAt = lines.indexOfFirst { it.trimEnd() == "Parameters:" }
        require(parametersAt >= 0) { "템플릿에 Parameters 가 없다" }
        val parametersEnd = (parametersAt + 1 until lines.size)
            .firstOrNull { lines[it].isNotBlank() && !lines[it].startsWith(" ") && !lines[it].startsWith("#") }
            ?: lines.size

        val missing = defaults.keys.toMutableSet()
        // 뒤에서부터 넣어야 앞 블록의 줄 번호가 밀리지 않는다
        for (start in (parametersAt + 1 until parametersEnd).reversed()) {
            val name = PARAMETER.matchEntire(lines[start])?.groupValues?.get(1) ?: continue
            val value = defaults[name] ?: continue
            missing -= name
            val end = (start + 1 until parametersEnd).firstOrNull { lines[it].isNotBlank() && !lines[it].startsWith("   ") }
                ?: parametersEnd
            val block = start + 1 until end
            val defaultLine = "    Default: \"$value\""
            val defaultAt = block.firstOrNull { PROPERTY.matchEntire(lines[it])?.groupValues?.get(1) == "Default" }
            if (defaultAt != null) {
                require(!continues(lines, defaultAt, end)) { "$name 의 Default 가 여러 줄이다" }
                lines[defaultAt] = defaultLine
            } else {
                val typeAt = block.firstOrNull { PROPERTY.matchEntire(lines[it])?.groupValues?.get(1) == "Type" }
                    ?: throw IllegalArgumentException("$name 에 Type 이 없다")
                lines.add(typeAt + 1, defaultLine)
            }
        }
        require(missing.isEmpty()) { "템플릿에 파라미터가 없다: ${missing.sorted()}" }
        return lines.joinToString("\n")
    }

    /** Default 값이 다음 줄로 이어지는지(블록 스칼라나 여섯 칸 들여쓴 줄). */
    private fun continues(lines: List<String>, at: Int, end: Int): Boolean =
        at + 1 < end && lines[at + 1].startsWith("      ")
}
