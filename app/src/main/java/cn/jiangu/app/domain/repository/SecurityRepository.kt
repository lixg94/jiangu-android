package cn.jiangu.app.domain.repository

import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId

interface SecurityRepository {
    suspend fun findById(id: SecurityId): Security?
    suspend fun search(query: String, limit: Int = 30): List<Security>
}
