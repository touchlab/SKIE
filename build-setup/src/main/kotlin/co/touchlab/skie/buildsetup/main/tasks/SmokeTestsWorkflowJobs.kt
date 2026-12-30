package co.touchlab.skie.buildsetup.main.tasks

import co.touchlab.skie.buildsetup.main.tasks.GeneratePrimarySmokeTestsCIActionTask.LibrariesTestBatch

/**
 * Settings shared by the smoke tests workflow generators.
 */
internal object SmokeTestsCIConfig {

    /**
     * Label of the Bitrise Build Hub machine pool (`bitrise-runner-<pool-name>`). Placeholder until the pool exists.
     */
    const val bitrisePoolLabel: String = "bitrise-runner-SKIE Smoke Tests"

    /**
     * Keep false until the Bitrise trial passed. While false, the push/PR and manual workflows run on the self-hosted runner.
     */
    const val pushRunnerIsBitrise: Boolean = false

    const val githubHostedRunner: String = "macos-14"

    const val selfHostedRunner: String = "self-hosted"

    const val pushAcceptanceShards: Int = 3

    const val pushTypeMappingShards: Int = 2

    /** Pull requests run only a sample of the library tests: [prSampleSlices] slices of [prSampleSliceSize] libraries spread evenly over the list. */
    const val prSampleSlices: Int = 10

    const val prSampleSliceSize: Int = 10

    /** The workflow that runs all library tests on `main` uses smaller batches, so a batch stays well below the 6 hour job limit. */
    const val mainLibrariesBatchSize: Int = 250

    /** Weekly runs of consecutive Kotlin versions are this many hours apart. */
    const val weeklySpacingHours: Int = 6

    /** Hour (UTC) of the first weekly run, on Saturday. */
    const val weeklyFirstRunHourUtc: Int = 5
}

/**
 * Cron expression (UTC) of the weekly run of the Kotlin version in position [slot] (0 = first, ordered ascending by name).
 * Day of week uses cron numbering: 6 = Saturday, 0 = Sunday, 1 = Monday, ...
 */
internal fun weeklyCron(slot: Int): String {
    val hoursSinceSaturdayMidnight = SmokeTestsCIConfig.weeklyFirstRunHourUtc + slot * SmokeTestsCIConfig.weeklySpacingHours
    val dayOfWeek = (6 + hoursSinceSaturdayMidnight / 24) % 7

    return "0 ${hoursSinceSaturdayMidnight % 24} * * $dayOfWeek"
}

internal data class SmokeTestsJobsSettings(
    val versionName: String,
    /** Literal text placed after `runs-on:`. */
    val runsOn: String,
    val acceptanceShards: Int,
    val typeMappingShards: Int,
    /**
     * Literal text of the `konan-cache-key` input of the `prepare-worker` action, or an empty string to not cache Kotlin/Native.
     * Caching is only useful on ephemeral machines. On a persistent (self-hosted) machine `~/.konan` holds tens of GB.
     */
    val konanCacheKey: String,
)

internal val smokeTestsPermissionsYaml: String = """
    permissions:
      contents: read
      checks: write
""".trimIndent()

/**
 * Generates the `jobs:` block. All jobs are independent (no `needs`), so they can run in parallel.
 */
internal fun smokeTestsJobsYaml(settings: SmokeTestsJobsSettings, librariesTestBatches: List<LibrariesTestBatch>): String {
    val jobs = listOf(
        acceptanceTestsJob(settings),
        gradleTestsJob(settings),
        typeMappingTestsJob(settings),
    ) + librariesTestBatches.map { librariesTestsJob(settings, it) }

    return jobsBlock(jobs)
}

/**
 * Generates the `jobs:` block with only the library tests.
 */
internal fun librariesJobsYaml(settings: SmokeTestsJobsSettings, librariesTestBatches: List<LibrariesTestBatch>): String =
    jobsBlock(librariesTestBatches.map { librariesTestsJob(settings, it) })

private fun jobsBlock(jobs: List<String>): String =
    "jobs:\n" + jobs.joinToString("\n\n") { it.prependIndent("  ") } + "\n"

private fun prepareWorkerSteps(settings: SmokeTestsJobsSettings): String {
    val cacheInput = if (settings.konanCacheKey.isEmpty()) "" else "\n  with:\n    konan-cache-key: ${settings.konanCacheKey}"

    return "- name: Checkout Repo\n" +
        "  uses: actions/checkout@v3\n" +
        "- name: Prepare Worker\n" +
        "  uses: ./.github/actions/prepare-worker" +
        cacheInput
}

private fun acceptanceTestsJob(settings: SmokeTestsJobsSettings): String =
    jobYaml(
        key = "acceptance-tests",
        name = "Acceptance Tests (${settings.versionName})",
        suite = "acceptance",
        shards = settings.acceptanceShards,
        runsOn = settings.runsOn,
        steps = prepareWorkerSteps(settings) + "\n" + $$"""
            - name: Run Acceptance Tests
              uses: gradle/gradle-build-action@v2.4.2
              with:
                arguments: ":acceptance-tests:functional:test -PversionSupport.kotlin.enabledVersions=$${settings.versionName}"
                build-root-directory: SKIE
              env:
                KOTLIN_LINK_MODE: ${{ inputs.linkage }}
                KOTLIN_BUILD_CONFIGURATION: ${{ inputs.configuration }}
        """.trimIndent(),
        stepsTrailer = $$"""
            # Log size can be too large which causes significant performance issues
            # - name: Publish Test Report
            #   uses: mikepenz/action-junit-report@v3
            #   if: ${{ failure() || success() }}
            #   with:
            #     check_name: "Smoke Test Reports - Functional Tests"
            #     report_paths: 'SKIE/acceptance-tests/build/test-results/functional__*/TEST-*.xml'
            #     require_tests: true
        """.trimIndent(),
    )

private fun gradleTestsJob(settings: SmokeTestsJobsSettings): String =
    jobYaml(
        key = "gradle-tests",
        name = "Gradle Tests (${settings.versionName})",
        suite = "gradle",
        shards = 1,
        runsOn = settings.runsOn,
        steps = prepareWorkerSteps(settings) + "\n" + $$"""
            - name: Run Gradle Tests
              uses: gradle/gradle-build-action@v2.4.2
              id: run-tests
              # TODO The targets cannot be selected at the moment due to a mismatch in the name used by Gradle and other kinds of tests
              # "-Pmatrix.targets=${{ inputs.target || 'macosArm64' }}"
              with:
                arguments: >-
                  :test
                  -PtestLevel=smoke
                  -PtestType=gradle
                  "-Pmatrix.targets=macosArm64"
                  "-Pmatrix.configurations=${{ inputs.configuration || 'debug' }}"
                  "-Pmatrix.linkModes=${{ inputs.linkage || 'static' }}"
                  "-PversionSupport.kotlin.enabledVersions=$${settings.versionName}"
                build-root-directory: test-runner
            - name: Publish Test Report
              uses: mikepenz/action-junit-report@v4
              if: ${{ failure() || success() }}
              with:
                check_name: "Smoke Test Reports - Gradle Tests"
                report_paths: 'test-runner/build/test-results/test/TEST-*.xml'
                require_tests: true
        """.trimIndent(),
        stepsTrailer = null,
    )

private fun typeMappingTestsJob(settings: SmokeTestsJobsSettings): String =
    jobYaml(
        key = "type-mapping-tests",
        name = "Type Mapping Tests (${settings.versionName})",
        suite = "type-mapping",
        shards = settings.typeMappingShards,
        runsOn = settings.runsOn,
        steps = prepareWorkerSteps(settings) + "\n" + $$"""
            - name: Run Type Mapping Tests
              uses: gradle/gradle-build-action@v2.4.2
              id: run-tests
              with:
                arguments: ":acceptance-tests:type-mapping:test -PversionSupport.kotlin.enabledVersions=$${settings.versionName}"
                build-root-directory: SKIE
              env:
                KOTLIN_LINK_MODE: ${{ inputs.linkage }}
                KOTLIN_TARGET: ${{ inputs.target }}
                KOTLIN_BUILD_CONFIGURATION: ${{ inputs.configuration }}
        """.trimIndent(),
        stepsTrailer = $$"""
            # Log size can be too large which causes significant performance issues
            # - name: Publish Test Report
            #   uses: mikepenz/action-junit-report@v3
            #   if: ${{ (failure() || success()) && steps.run-tests.outcome != 'skipped' }}
            #   with:
            #     check_name: "Smoke Test Reports - Type Mapping Tests"
            #     report_paths: 'SKIE/acceptance-tests/build/test-results/type-mapping__*/TEST-*.xml'
            #     require_tests: true
        """.trimIndent(),
    )

private fun librariesTestsJob(settings: SmokeTestsJobsSettings, batch: LibrariesTestBatch): String =
    jobYaml(
        key = "external-libraries-tests-${batch.range}",
        name = "External Libraries Tests (${settings.versionName}) ${batch.range}",
        suite = "lib-${batch.range}",
        shards = 1,
        runsOn = settings.runsOn,
        steps = prepareWorkerSteps(settings) + "\n" + $$"""
            - name: Run External Libraries Tests
              uses: gradle/gradle-build-action@v2.4.2
              with:
                arguments: ":acceptance-tests:libraries:test -PversionSupport.kotlin.enabledVersions=$${settings.versionName}"
                build-root-directory: SKIE
              env:
                KOTLIN_LINK_MODE: ${{ inputs.linkage }}
                KOTLIN_BUILD_CONFIGURATION: ${{ inputs.configuration }}
                onlyIndices: "$${batch.indices}"
        """.trimIndent(),
        stepsTrailer = $$"""
            # Log size can be too large which causes significant performance issues
            # - name: Publish Test Report
            #   uses: mikepenz/action-junit-report@v3
            #   if: ${{ failure() || success() }}
            #   with:
            #     check_name: "Smoke Test Reports - External Libraries Tests"
            #     report_paths: 'SKIE/acceptance-tests/build/test-results/libraries__*/TEST-*.xml'
            #     require_tests: true
        """.trimIndent(),
    )

/**
 * Builds one job with its top-level key at column 0.
 *
 * When [shards] is greater than 1 the job becomes a matrix over the shard index and every `env:` block of the steps
 * receives `shardIndex` / `shardCount`. [steps] must therefore end its `env:` block (if it has one) as its last key.
 */
private fun jobYaml(
    key: String,
    name: String,
    suite: String,
    shards: Int,
    runsOn: String,
    steps: String,
    stepsTrailer: String?,
): String {
    val sharded = shards > 1

    val header = buildList {
        add("$key:")
        add("  name: $name" + if (sharded) " [shard \${{ matrix.shard }}]" else "")
        add("  if: |-")
        add("    (!inputs.suites || (contains(inputs.suites, '$suite') && !contains(inputs.suites, '!$suite')))")
        add("  runs-on: $runsOn")

        if (sharded) {
            add("  strategy:")
            add("    fail-fast: false")
            add("    matrix:")
            add("      shard: [${(0 until shards).joinToString(", ")}]")
        }

        add("  steps:")
    }

    val stepsWithShardEnv = if (sharded) {
        steps + "\n    shardIndex: \${{ matrix.shard }}\n    shardCount: \"$shards\""
    } else {
        steps
    }

    return (
        header.joinToString("\n") + "\n" +
            stepsWithShardEnv.prependIndent("    ") +
            (stepsTrailer?.let { "\n" + it.prependIndent("    ") } ?: "")
        )
}
