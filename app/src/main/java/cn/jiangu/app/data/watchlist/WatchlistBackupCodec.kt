package cn.jiangu.app.data.watchlist

import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.WatchlistEntry
import cn.jiangu.app.domain.model.WatchlistValidator
import cn.jiangu.app.domain.model.WatchlistValidationResult
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * Fully validates a portable watchlist backup without constructing or opening SQLite.
 * The returned snapshot is the only input accepted by recovery-only database writes.
 */
data class ValidatedWatchlistBackup(
    val createdAt: Instant,
    val entries: List<WatchlistEntry>
)

object WatchlistBackupCodec {
    const val FORMAT = "jiangu-watchlist-backup"
    const val FORMAT_VERSION = 1

    fun parse(json: String): ValidatedWatchlistBackup {
        val root = JSONObject(json)
        require(root.opt("format") is String && root.getString("format") == FORMAT) {
            "不支持的备份格式"
        }
        val formatVersion = root.opt("formatVersion") as? Number
        require(formatVersion?.toString()?.toLongOrNull() == FORMAT_VERSION.toLong()) {
            "不支持的备份版本"
        }
        require(root.opt("createdAt") is String) { "备份时间字段无效" }
        val backupCreatedAt = Instant.parse(root.getString("createdAt"))
        val array = root.opt("entries") as? JSONArray ?: error("备份缺少 entries 数组")
        val ids = mutableSetOf<UUID>()
        val securities = mutableSetOf<String>()
        val entries = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: error("第 ${index + 1} 条记录格式无效")
                val requiredStrings = listOf(
                    "id", "securityId", "symbol", "securityName", "exchange",
                    "note", "createdAt", "updatedAt"
                )
                require(requiredStrings.all { item.opt(it) is String }) {
                    "第 ${index + 1} 条记录包含无效字段"
                }
                val sortOrderValue = item.opt("sortOrder") as? Number
                require(sortOrderValue?.toString()?.toLongOrNull() != null) { "排序字段无效" }
                require(item.isNull("board") || item.opt("board") is String) { "板块字段无效" }
                val idText = item.getString("id")
                val id = UUID.fromString(idText)
                require(id.toString() == idText.lowercase()) { "记录 UUID 格式无效" }
                val securityId = item.getString("securityId")
                val exchange = Exchange.valueOf(item.getString("exchange"))
                val sortOrder = requireNotNull(sortOrderValue.toString().toLongOrNull())
                val entry = WatchlistEntry(
                    id = id,
                    security = Security(
                        SecurityId(securityId),
                        item.getString("symbol"),
                        item.getString("securityName"),
                        exchange,
                        if (item.isNull("board")) null else item.getString("board")
                    ),
                    note = item.getString("note"),
                    sortOrder = sortOrder,
                    createdAt = Instant.parse(item.getString("createdAt")),
                    updatedAt = Instant.parse(item.getString("updatedAt"))
                )
                require(ids.add(id)) { "备份包含重复记录 ID" }
                require(securities.add(securityId)) { "备份包含重复证券" }
                require(securityId.startsWith("${exchange.name}:")) { "证券标识与交易所不匹配" }
                val validation = WatchlistValidator.validateEntry(entry)
                require(validation == WatchlistValidationResult.Valid) {
                    (validation as? WatchlistValidationResult.Invalid)?.reason ?: "备份记录无效"
                }
                add(entry)
            }
        }
        return ValidatedWatchlistBackup(backupCreatedAt, entries.toList())
    }
}
