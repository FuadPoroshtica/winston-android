package lo.cafe.winston.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/*
 * Port of the Core Data model (`winston/winston.xcdatamodeld`): cached subscriptions and multis per account,
 * seen posts, collapsed comments, reply drafts and flair/custom filters.
 */

@Entity(tableName = "cached_subs", primaryKeys = ["credentialId", "name"])
data class CachedSub(
    val credentialId: String,
    /** t5_ fullname. */
    val name: String,
    val displayName: String,
    val title: String? = null,
    val iconUrl: String? = null,
    val keyColor: String? = null,
    val bannerUrl: String? = null,
    val subscribers: Int? = null,
    val over18: Boolean = false,
    val userIsSubscriber: Boolean = true,
    val userHasFavorited: Boolean = false,
    val userIsModerator: Boolean = false,
    val url: String? = null,
)

@Entity(tableName = "cached_multis", primaryKeys = ["credentialId", "path"])
data class CachedMulti(
    val credentialId: String,
    val path: String,
    val name: String,
    val displayName: String,
    val iconUrl: String? = null,
    val keyColor: String? = null,
    val over18: Boolean = false,
    /** Comma-separated subreddit display names. */
    val subreddits: String = "",
) {
    val subredditList: List<String> get() = subreddits.split(',').filter { it.isNotBlank() }
}

@Entity(tableName = "seen_posts", primaryKeys = ["postId"])
data class SeenPost(
    val postId: String,
    val numComments: Int = 0,
    /** Comma-separated bare comment ids seen on the last visit. */
    val seenComments: String? = null,
    val seenAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "collapsed_comments", primaryKeys = ["commentId"])
data class CollapsedComment(val commentId: String, val collapsedAt: Long = System.currentTimeMillis())

@Entity(tableName = "reply_drafts", primaryKeys = ["thingId"])
data class ReplyDraft(val thingId: String, val text: String, val updatedAt: Long = System.currentTimeMillis())

/** Port of `CachedFilter`: flair statistics ("flair") and custom keyword filters ("filter") per subreddit. */
@Entity(tableName = "cached_filters", primaryKeys = ["subredditKey", "type", "text"])
data class CachedFilter(
    val subredditKey: String,
    val type: String,
    val text: String,
    val textColor: String = "000000",
    val backgroundColor: String = "D5D7D9",
    val occurrences: Int = 0,
)

@Dao
interface SubsDao {
    @Query("SELECT * FROM cached_subs WHERE credentialId = :credentialId ORDER BY displayName COLLATE NOCASE")
    fun observe(credentialId: String): Flow<List<CachedSub>>

    @Query("SELECT * FROM cached_subs WHERE credentialId = :credentialId")
    suspend fun all(credentialId: String): List<CachedSub>

    @Query("SELECT * FROM cached_subs WHERE credentialId = :credentialId AND (name = :key OR displayName = :key COLLATE NOCASE) LIMIT 1")
    suspend fun find(credentialId: String, key: String): CachedSub?

    @Query("SELECT * FROM cached_subs WHERE credentialId = :credentialId AND (name = :key OR displayName = :key COLLATE NOCASE) LIMIT 1")
    fun observeOne(credentialId: String, key: String): Flow<CachedSub?>

    @Upsert
    suspend fun upsert(subs: List<CachedSub>)

    @Query("DELETE FROM cached_subs WHERE credentialId = :credentialId AND name = :name")
    suspend fun delete(credentialId: String, name: String)

    @Query("DELETE FROM cached_subs WHERE credentialId = :credentialId AND name NOT IN (:keep)")
    suspend fun deleteExcept(credentialId: String, keep: List<String>)

    @Query("DELETE FROM cached_subs WHERE credentialId NOT IN (:credentialIds)")
    suspend fun deleteOrphans(credentialIds: List<String>)

    @Query("DELETE FROM cached_subs")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(credentialId: String, subs: List<CachedSub>) {
        if (subs.isEmpty()) {
            deleteExcept(credentialId, listOf("__none__"))
        } else {
            deleteExcept(credentialId, subs.map { it.name })
            upsert(subs)
        }
    }
}

@Dao
interface MultisDao {
    @Query("SELECT * FROM cached_multis WHERE credentialId = :credentialId ORDER BY displayName COLLATE NOCASE")
    fun observe(credentialId: String): Flow<List<CachedMulti>>

    @Upsert
    suspend fun upsert(multis: List<CachedMulti>)

    @Query("DELETE FROM cached_multis WHERE credentialId = :credentialId AND path NOT IN (:keep)")
    suspend fun deleteExcept(credentialId: String, keep: List<String>)

    @Query("DELETE FROM cached_multis WHERE credentialId NOT IN (:credentialIds)")
    suspend fun deleteOrphans(credentialIds: List<String>)

    @Query("DELETE FROM cached_multis")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(credentialId: String, multis: List<CachedMulti>) {
        deleteExcept(credentialId, multis.map { it.path }.ifEmpty { listOf("__none__") })
        if (multis.isNotEmpty()) upsert(multis)
    }
}

@Dao
interface SeenDao {
    @Query("SELECT * FROM seen_posts WHERE postId IN (:ids)")
    suspend fun find(ids: List<String>): List<SeenPost>

    @Query("SELECT * FROM seen_posts WHERE postId = :id")
    suspend fun find(id: String): SeenPost?

    @Query("SELECT postId FROM seen_posts")
    fun observeIds(): Flow<List<String>>

    @Query("SELECT * FROM seen_posts")
    fun observeAll(): Flow<List<SeenPost>>

    @Upsert
    suspend fun upsert(post: SeenPost)

    @Query("DELETE FROM seen_posts WHERE postId = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM seen_posts")
    suspend fun clear()
}

@Dao
interface CollapsedDao {
    @Query("SELECT commentId FROM collapsed_comments WHERE commentId IN (:ids)")
    suspend fun findCollapsed(ids: List<String>): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(comment: CollapsedComment)

    @Query("DELETE FROM collapsed_comments WHERE commentId = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM collapsed_comments")
    suspend fun clear()
}

@Dao
interface DraftsDao {
    @Query("SELECT * FROM reply_drafts WHERE thingId = :thingId")
    suspend fun find(thingId: String): ReplyDraft?

    @Upsert
    suspend fun upsert(draft: ReplyDraft)

    @Query("DELETE FROM reply_drafts WHERE thingId = :thingId")
    suspend fun delete(thingId: String)

    @Query("DELETE FROM reply_drafts")
    suspend fun clear()
}

@Dao
interface FiltersDao {
    @Query("SELECT * FROM cached_filters WHERE subredditKey = :key ORDER BY occurrences DESC")
    fun observe(key: String): Flow<List<CachedFilter>>

    @Query("SELECT * FROM cached_filters WHERE subredditKey = :key")
    suspend fun all(key: String): List<CachedFilter>

    @Upsert
    suspend fun upsert(filters: List<CachedFilter>)

    @Query("DELETE FROM cached_filters WHERE subredditKey = :key AND type = :type AND text = :text")
    suspend fun delete(key: String, type: String, text: String)

    @Query("DELETE FROM cached_filters WHERE subredditKey = :key AND type = 'flair'")
    suspend fun resetFlairs(key: String)

    @Query("DELETE FROM cached_filters")
    suspend fun clear()
}

@Database(
    entities = [CachedSub::class, CachedMulti::class, SeenPost::class, CollapsedComment::class, ReplyDraft::class, CachedFilter::class],
    version = 1,
    exportSchema = false,
)
abstract class WinstonDatabase : RoomDatabase() {
    abstract fun subs(): SubsDao
    abstract fun multis(): MultisDao
    abstract fun seen(): SeenDao
    abstract fun collapsed(): CollapsedDao
    abstract fun drafts(): DraftsDao
    abstract fun filters(): FiltersDao

    companion object {
        fun create(context: Context): WinstonDatabase =
            Room.databaseBuilder(context.applicationContext, WinstonDatabase::class.java, "winston.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
