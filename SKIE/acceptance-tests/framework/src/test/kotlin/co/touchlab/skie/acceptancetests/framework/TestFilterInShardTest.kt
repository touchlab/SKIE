package co.touchlab.skie.acceptancetests.framework

import co.touchlab.skie.acceptancetests.framework.internal.testrunner.phases.kotlin.CompilerArgumentsProvider
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText

class TestFilterInShardTest : FunSpec(
    {
        test("InShard keeps every test of a real test tree in exactly one shard") {
            val root = createTempDirectory("shard-filter-test")

            try {
                repeat(5) { group ->
                    val directory = root.resolve("group$group").createDirectories()

                    repeat(10) { test ->
                        directory.resolve("test$test.swift").writeText("")
                    }
                }

                val tests = TestNode(root, root.resolve("output"), CompilerArgumentsProvider()).allTests()

                tests.size shouldBe 50

                (1..6).forEach { count ->
                    tests.forEach { test ->
                        val matchingShards = (0 until count).count { TestFilter.InShard(Shard(it, count)).shouldBeEvaluated(test) }

                        matchingShards shouldBe 1
                    }
                }
            } finally {
                root.toFile().deleteRecursively()
            }
        }
    },
)

private fun TestNode.allTests(): List<TestNode.Test> = when (this) {
    is TestNode.Container -> directChildren.flatMap { it.allTests() }
    is TestNode.Test -> listOf(this)
}
