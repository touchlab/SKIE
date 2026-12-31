package co.touchlab.skie.acceptancetests.framework

import co.touchlab.skie.acceptancetests.framework.util.TestProperties

/**
 * One slice of a test suite that is split across several CI jobs.
 *
 * Configured with the `shardIndex` and `shardCount` test properties (environment variables or system properties).
 */
class Shard(val index: Int, val count: Int) {

    init {
        require(count >= 1) { "shardCount must be at least 1, but was $count." }
        require(index in 0 until count) { "shardIndex must be in 0 until shardCount ($count), but was $index." }
    }

    /**
     * Assigns items identified by a stable string (e.g. a test's full name) to shards.
     * [String.hashCode] is specified by the JDK, so the assignment is identical across JVMs and runs.
     */
    fun containsKey(key: String): Boolean =
        Math.floorMod(key.hashCode(), count) == index

    fun containsIndex(itemIndex: Int): Boolean =
        itemIndex % count == index

    override fun toString(): String = "$index/$count"

    companion object {

        const val INDEX_PROPERTY = "shardIndex"

        const val COUNT_PROPERTY = "shardCount"

        fun fromProperties(): Shard? =
            fromValues(TestProperties[INDEX_PROPERTY], TestProperties[COUNT_PROPERTY])

        fun fromValues(index: String?, count: String?): Shard? {
            val rawIndex = index?.takeIf { it.isNotBlank() }
            val rawCount = count?.takeIf { it.isNotBlank() }

            if (rawIndex == null && rawCount == null) {
                return null
            }

            requireNotNull(rawIndex) { "$COUNT_PROPERTY is set, so $INDEX_PROPERTY must be set as well." }
            requireNotNull(rawCount) { "$INDEX_PROPERTY is set, so $COUNT_PROPERTY must be set as well." }

            val parsedIndex = requireNotNull(rawIndex.toIntOrNull()) { "$INDEX_PROPERTY must be an integer, but was '$rawIndex'." }
            val parsedCount = requireNotNull(rawCount.toIntOrNull()) { "$COUNT_PROPERTY must be an integer, but was '$rawCount'." }

            return Shard(parsedIndex, parsedCount)
        }
    }
}

fun shardSummaryLine(suite: String, shard: Shard?, ran: Int, total: Int): String =
    "SHARD_SUMMARY suite=$suite shard=${shard ?: "none"} ran=$ran total=$total"
