package com.example

import com.example.data.remote.KickoffStaticIndexManager
import com.example.data.repository.FootballRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KickoffCoverageAndWorkerGuardTest {

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("..", relativePath),
            File("../..", relativePath)
        )
        return candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("Could not locate repo file '$relativePath' from cwd=${File(".").absolutePath}")
    }

    @Test
    fun t031_staticIndexParsesCoverageV2AndIdentifiesUncoveredMenaCafTournaments() {
        try {
            val v2Json = """
                {
                  "schemaVersion": 2,
                  "minTzdata": "2026c",
                  "generatedAtEpochMs": 1795719600000,
                  "windowStartDate": "2026-11-26",
                  "windowEndDate": "2026-12-03",
                  "coverage": {
                    "premier_league": 5,
                    "laliga": 4,
                    "serie_a": 3,
                    "bundesliga": 3,
                    "ligue_1": 3,
                    "uefa_cl": 2,
                    "uefa_el": 0,
                    "botola_pro": 0,
                    "saudi_pro": 0,
                    "caf_cl": 0,
                    "caf_confed": 0,
                    "intl_official": 0,
                    "intl_friendly": 0
                  },
                  "providerCounts": {
                    "football_data": 20,
                    "api_football": 0,
                    "espn_soccer": 0
                  },
                  "days": {
                    "2026-11-28": [
                      {
                        "canonicalId": "premier_league|2026-11-28|arsenal|chelsea",
                        "tournamentId": "premier_league",
                        "tournamentName": "Premier League",
                        "tournamentRegion": "England",
                        "kickoffEpochMs": 1795809600000,
                        "status": "UPCOMING",
                        "homeTeamName": "Arsenal",
                        "awayTeamName": "Chelsea",
                        "sourceProvider": "football_data"
                      },
                      {
                        "canonicalId": "laliga|2026-11-28|real madrid|barcelona",
                        "tournamentId": "laliga",
                        "tournamentName": "LaLiga EA Sports",
                        "tournamentRegion": "Spain",
                        "kickoffEpochMs": 1795816800000,
                        "status": "UPCOMING",
                        "homeTeamName": "Real Madrid",
                        "awayTeamName": "Barcelona",
                        "sourceProvider": "football_data"
                      }
                    ]
                  }
                }
            """.trimIndent()

            KickoffStaticIndexManager.loadFromJsonStringForTest(v2Json)

            assertEquals("2026c", KickoffStaticIndexManager.minTzdata)
            assertEquals(20, KickoffStaticIndexManager.providerCounts["football_data"])
            assertEquals(0, KickoffStaticIndexManager.providerCounts["espn_soccer"])

            val covered = KickoffStaticIndexManager.getCoveredTournamentIds()
            assertTrue(covered.contains("premier_league"))
            assertTrue(covered.contains("laliga"))
            assertTrue(covered.contains("serie_a"))
            assertTrue(covered.contains("bundesliga"))
            assertTrue(covered.contains("ligue_1"))
            assertTrue(covered.contains("uefa_cl"))
            assertFalse(covered.contains("botola_pro"))
            assertFalse(covered.contains("saudi_pro"))
            assertFalse(covered.contains("caf_cl"))
            assertFalse(covered.contains("caf_confed"))

            val allTournamentIds = FootballRepository.ALL_TOURNAMENTS.map { it.tournamentId }.toSet()
            val uncovered = KickoffStaticIndexManager.getUncoveredTournamentIds(allTournamentIds)
            assertTrue("botola_pro must be flagged uncovered", uncovered.contains("botola_pro"))
            assertTrue("saudi_pro must be flagged uncovered", uncovered.contains("saudi_pro"))
            assertTrue("caf_cl must be flagged uncovered", uncovered.contains("caf_cl"))
            assertTrue("caf_confed must be flagged uncovered", uncovered.contains("caf_confed"))
            assertFalse("premier_league is already covered", uncovered.contains("premier_league"))
            assertFalse("laliga is already covered", uncovered.contains("laliga"))
            assertFalse("serie_a is already covered", uncovered.contains("serie_a"))
            assertFalse("bundesliga is already covered", uncovered.contains("bundesliga"))
            assertFalse("ligue_1 is already covered", uncovered.contains("ligue_1"))

            // Backward compatibility: v1 JSON without coverage{}, minTzdata, or providerCounts{}
            val v1LegacyJson = """
                {
                  "schemaVersion": 1,
                  "generatedAtEpochMs": 1795719600000,
                  "windowStartDate": "2026-11-26",
                  "windowEndDate": "2026-12-03",
                  "days": {
                    "2026-11-28": [
                      {
                        "canonicalId": "premier_league|2026-11-28|liverpool|everton",
                        "tournamentId": "premier_league",
                        "tournamentName": "Premier League",
                        "tournamentRegion": "England",
                        "kickoffEpochMs": 1795809600000,
                        "status": "UPCOMING",
                        "homeTeamName": "Liverpool",
                        "awayTeamName": "Everton",
                        "sourceProvider": "football_data"
                      }
                    ]
                  }
                }
            """.trimIndent()

            KickoffStaticIndexManager.loadFromJsonStringForTest(v1LegacyJson)

            assertEquals("2026c", KickoffStaticIndexManager.minTzdata)
            assertEquals(setOf("premier_league"), KickoffStaticIndexManager.getCoveredTournamentIds())
            assertEquals(1, KickoffStaticIndexManager.providerCounts["football_data"])

            val uncoveredLegacy = KickoffStaticIndexManager.getUncoveredTournamentIds(allTournamentIds)
            assertTrue(uncoveredLegacy.contains("botola_pro"))
            assertTrue(uncoveredLegacy.contains("saudi_pro"))
            assertTrue(uncoveredLegacy.contains("caf_cl"))
            assertTrue(uncoveredLegacy.contains("caf_confed"))
            assertFalse(uncoveredLegacy.contains("premier_league"))
        } finally {
            KickoffStaticIndexManager.clearForTest()
        }
    }

    @Test
    fun t031_workerScriptInspectsApiFootballHttp200ErrorsAndGuardsEmptyCacheOverwrite() {
        val workerFile = resolveRepoFile("cloudflare-worker/src/index.ts")
        val source = workerFile.readText(Charsets.UTF_8)

        // 1. Inspects HTTP 200 payload.errors for both array and object payloads
        assertTrue(
            "Worker must inspect payload.errors",
            source.contains("extractApiFootballErrors(payload.errors)")
        )
        assertTrue(
            "Worker must handle array errors",
            source.contains("Array.isArray(rawErrors)")
        )
        assertTrue(
            "Worker must handle object errors via Object.values",
            source.contains("typeof rawErrors === \"object\"") &&
                source.contains("Object.values(rawErrors")
        )
        assertTrue(
            "Worker must detect rate-limit errors in HTTP 200 JSON body and return ok: false",
            source.contains("lowerErr.includes(\"limit\")") &&
                source.contains("lowerErr.includes(\"rate\")") &&
                source.contains("return { ok: false, rateLimited, matches: [] };")
        )

        // 2. Empty-cache overwrite guard: serves last-good non-empty snapshot with stale: true
        assertTrue(
            "Worker must guard empty degraded responses against overwriting cache",
            source.contains("if (matches.length === 0 && !upstreamOk)")
        )
        assertTrue(
            "Worker must look up lastGoodCacheKey and emit stale: true fallback",
            source.contains("lastGoodCacheKey") &&
                source.contains("stale: true") &&
                source.contains("STALE-FALLBACK")
        )
        assertTrue(
            "Worker must only cache primary response when upstreamOk or matches non-empty",
            source.contains("if (upstreamOk || matches.length > 0)")
        )
    }

    @Test
    fun t031_buildKickoffIndexEmitsCoverageAndMinTzdata2026c() {
        val scriptFile = resolveRepoFile("scripts/build_kickoff_index.py")
        val source = scriptFile.readText(Charsets.UTF_8)

        assertTrue(
            "Builder must set SCHEMA_VERSION = 2",
            source.contains("SCHEMA_VERSION = 2")
        )
        assertTrue(
            "Builder must set MIN_TZDATA = \"2026c\"",
            source.contains("MIN_TZDATA = \"2026c\"")
        )
        assertTrue(
            "Builder payload must emit minTzdata, coverage, and providerCounts",
            source.contains("\"minTzdata\": MIN_TZDATA") &&
                source.contains("\"coverage\": coverage") &&
                source.contains("\"providerCounts\": provider_counts")
        )
        assertTrue(
            "Builder must send browser User-Agent header on ESPN requests",
            source.contains("BROWSER_USER_AGENT") &&
                source.contains("\"User-Agent\": BROWSER_USER_AGENT")
        )
        assertTrue(
            "Builder must print [WARN] diagnostics when ESPN or MENA/CAF return 0 rows",
            source.contains("MENA_CAF_TOURNAMENT_IDS") &&
                source.contains("[WARN]")
        )
    }
}
