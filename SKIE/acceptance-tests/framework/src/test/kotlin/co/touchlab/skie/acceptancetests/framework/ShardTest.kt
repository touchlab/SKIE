package co.touchlab.skie.acceptancetests.framework

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class ShardTest : FunSpec(
    {
        test("every key lands in exactly one shard") {
            val keys = (0 until 500).map { "tests/group$it/test$it" }

            (1..8).forEach { count ->
                keys.forEach { key ->
                    val matchingShards = (0 until count).count { Shard(it, count).containsKey(key) }

                    matchingShards shouldBe 1
                }
            }
        }

        test("every item index lands in exactly one shard") {
            (1..8).forEach { count ->
                (0 until 100).forEach { itemIndex ->
                    val matchingShards = (0 until count).count { Shard(it, count).containsIndex(itemIndex) }

                    matchingShards shouldBe 1
                }
            }
        }

        test("fromValues returns null when nothing is set") {
            Shard.fromValues(null, null) shouldBe null
            Shard.fromValues("", "") shouldBe null
        }

        test("fromValues parses a valid shard") {
            val shard = Shard.fromValues("2", "6")

            shard?.index shouldBe 2
            shard?.count shouldBe 6
            shard.toString() shouldBe "2/6"
        }

        test("fromValues names shardCount when only the index is set") {
            shouldThrow<IllegalArgumentException> { Shard.fromValues("2", null) }.message shouldContain "shardCount"
        }

        test("fromValues names shardIndex when only the count is set") {
            shouldThrow<IllegalArgumentException> { Shard.fromValues(null, "3") }.message shouldContain "shardIndex"
        }

        test("fromValues rejects invalid values") {
            listOf(
                "3" to "3",
                "-1" to "3",
                "0" to "0",
                "a" to "2",
                "1" to "b",
            ).forEach { (index, count) ->
                shouldThrow<IllegalArgumentException> { Shard.fromValues(index, count) }
            }
        }

        test("summary line has the documented format") {
            shardSummaryLine("acceptance", Shard(1, 6), ran = 40, total = 240) shouldBe
                "SHARD_SUMMARY suite=acceptance shard=1/6 ran=40 total=240"

            shardSummaryLine("type-mapping", null, ran = 7, total = 7) shouldBe
                "SHARD_SUMMARY suite=type-mapping shard=none ran=7 total=7"
        }
    },
)
