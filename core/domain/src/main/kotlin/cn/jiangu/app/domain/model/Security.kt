package cn.jiangu.app.domain.model

@JvmInline
value class SecurityId(val value: String)

enum class Exchange { SSE, SZSE, BSE }

data class Security(
    val id: SecurityId,
    val symbol: String,
    val name: String,
    val exchange: Exchange,
    val board: String? = null
)
