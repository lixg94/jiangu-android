package cn.jiangu.app

import android.content.Context
import cn.jiangu.app.data.watchlist.WatchlistDatabase

/**
 * Application composition root. Concrete data adapters are created here and
 * exposed to UI as narrow operations rather than leaking database types.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    fun exportWatchlistBackup(): String {
        val database = WatchlistDatabase(appContext)
        return try {
            database.exportBackupJson()
        } finally {
            database.close()
        }
    }
}
