package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.example.data.repository.FootballMatch
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatComparison
import com.example.data.repository.MatchStatus
import com.example.data.repository.ProviderPercentageUnit
import com.example.data.repository.StatComparisonKind
import com.example.ui.home.MatchCenterFullDialog
import com.example.ui.home.PhoneMatchStatsTabContent
import com.example.ui.home.buildPhonePassingAnalysisModel
import com.example.ui.home.computePhoneStatBarGeometry
import com.example.ui.theme.LocalReducedMotion
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MatchStatsPercentagePh51Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val enricher = MatchCenterEnricher(OkHttpClient())

    private fun buildAlKholoodMatch() = FootballMatch(
        matchId = "spl_ak_ah", tournamentId = "spl", tournamentName = "Saudi Pro League",
        tournamentRegion = "Asia", stageOrRound = "Matchday 28", dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "19:00", kickoffDateFormatted = "Today", status = MatchStatus.FINISHED,
        liveMinuteOrBadge = "FT", homeTeamId = "ak", homeTeamName = "Al Kholood", homeTeamBadge = "",
        homeScore = 2, awayTeamId = "ah", awayTeamName = "Al Hazem", awayTeamBadge = "", awayScore = 1,
        halfTimeScore = "1 - 0", stadiumName = "Ar Rass Stadium", cityName = "Ar Rass",
        beinChannel = "SSC 1 HD", beinChannelNumberHint = "1", kickoffEpochMs = 1_767_200_000_000L
    )

    private fun buildEspnBoxscoreJson(
        homePassDisplay: String = "0.9",
        awayPassDisplay: String = "0.8",
        homePassNumeric: Double? = 0.873,
        awayPassNumeric: Double? = 0.823,
        includePassCounts: Boolean = true,
        passPctPeriod: String? = null,
        countsPeriod: String? = null
    ): JSONObject {
        val hVal = homePassNumeric?.let { ""","value":$it""" } ?: ""
        val aVal = awayPassNumeric?.let { ""","value":$it""" } ?: ""
        val pctP = passPctPeriod?.let { ""","period":"$it"""" } ?: ""
        val cntP = countsPeriod?.let { ""","period":"$it"""" } ?: ""
        val hCnt = if (includePassCounts) """,{"name":"accuratePasses","displayValue":"396","value":396$cntP},{"name":"totalPasses","displayValue":"450","value":450$cntP}""" else ""
        val aCnt = if (includePassCounts) """,{"name":"accuratePasses","displayValue":"280","value":280$cntP},{"name":"totalPasses","displayValue":"350","value":350$cntP}""" else ""
        return JSONObject(
            """
            {"boxscore":{"teams":[
              {"homeAway":"home","team":{"displayName":"Al Kholood"},"statistics":[
                {"name":"possessionPct","displayValue":"64.9","value":64.9},
                {"name":"passPct","displayValue":"$homePassDisplay"$hVal$pctP},
                {"name":"totalShots","displayValue":"15","value":15}$hCnt
              ]},
              {"homeAway":"away","team":{"displayName":"Al Hazem"},"statistics":[
                {"name":"possessionPct","displayValue":"35.1","value":35.1},
                {"name":"passPct","displayValue":"$awayPassDisplay"$aVal$pctP},
                {"name":"totalShots","displayValue":"9","value":9}$aCnt
              ]}
            ]}}
            """.trimIndent()
        )
    }

    @Test
    fun normalizeProviderPercentage_exactRoundingPrecisionProvenancePeriodsAndEdgeCases() {
        // 1. Disputed examples: conflicting raw 0.873 vs 396/450 (88%) and 0.823 vs 280/350 (80%)
        // Beyond legitimate 3-decimal rounding precision (±0.05%) -> retain verified %, suppress counts
        val conflictHome = enricher.normalizeProviderPercentage(
            "0.9", 0.873, ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, 396.0, 450.0
        )
        assertEquals(87.3, conflictHome!!.percentagePoints, 0.001)
        assertEquals("87.3%", conflictHome.displayText)
        assertFalse("396/450 (88%) conflicts with 0.873 beyond ±0.05%", conflictHome.countsCompatible)

        val conflictAway = enricher.normalizeProviderPercentage(
            "0.8", 0.823, ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, 280.0, 350.0
        )
        assertEquals(82.3, conflictAway!!.percentagePoints, 0.001)
        assertEquals("82.3%", conflictAway.displayText)
        assertFalse("280/350 (80%) conflicts with 0.823 beyond ±0.05%", conflictAway.countsCompatible)

        // 2. Compatible within legitimate rounding precision: 396/450 with rounded "0.9" (±5%) -> 88%
        val roundedHome = enricher.normalizeProviderPercentage(
            "0.9", null, ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, 396.0, 450.0
        )
        assertEquals(88.0, roundedHome!!.percentagePoints, 0.001)
        assertEquals("88%", roundedHome.displayText)
        assertTrue(roundedHome.countsCompatible)

        // Compatible 3-decimal raw: 393/450 (87.333%) agrees with 0.873 within ±0.05%
        val exactMatch = enricher.normalizeProviderPercentage(
            "0.9", 0.873, ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, 393.0, 450.0
        )
        assertEquals(87.3, exactMatch!!.percentagePoints, 0.001)
        assertEquals("87.3%", exactMatch.displayText)
        assertTrue(exactMatch.countsCompatible)

        // 3. Valid raw percentage without counts
        val noCounts = enricher.normalizeProviderPercentage("0.8", 0.823, ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO)
        assertEquals("82.3%", noCounts!!.displayText)
        assertFalse(noCounts.countsCompatible)
        assertEquals("90%", enricher.normalizeProviderPercentage("0.9", null, ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO)?.displayText)

        // 4. Explicit "%" strings and percentage points NEVER multiplied by 100
        for (unit in ProviderPercentageUnit.entries) {
            assertEquals("0.9%", enricher.normalizeProviderPercentage("0.9%", expectedUnit = unit)?.displayText)
            assertEquals("88%", enricher.normalizeProviderPercentage("88%", expectedUnit = unit)?.displayText)
        }
        listOf("0.9" to "0.9%", "1" to "1%", "64.9" to "64.9%", "35.1" to "35.1%", "99.9" to "99.9%", "100" to "100%").forEach { (raw, exp) ->
            assertEquals(exp, enricher.normalizeProviderPercentage(raw, expectedUnit = ProviderPercentageUnit.EXPLICIT_PERCENT_STRING_OR_POINTS)?.displayText)
        }

        // 5. Genuine zero, invalid denominators, completed > attempted, malformed/missing
        val zeroCompatible = enricher.normalizeProviderPercentage("0", expectedUnit = ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, completedCount = 0.0, attemptedCount = 12.0)
        assertEquals("0%", zeroCompatible!!.displayText)
        assertTrue(zeroCompatible.countsCompatible)
        val zeroConflict = enricher.normalizeProviderPercentage("0%", expectedUnit = ProviderPercentageUnit.EXPLICIT_PERCENT_STRING_OR_POINTS, completedCount = 10.0, attemptedCount = 100.0)
        assertEquals("0%", zeroConflict!!.displayText)
        assertFalse(zeroConflict.countsCompatible)

        val zeroAttempts = enricher.normalizeProviderPercentage("0.9", expectedUnit = ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, completedCount = 0.0, attemptedCount = 0.0)
        assertEquals("90%", zeroAttempts!!.displayText)
        assertFalse(zeroAttempts.countsCompatible)
        val overAttempted = enricher.normalizeProviderPercentage("0.9", expectedUnit = ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, completedCount = 500.0, attemptedCount = 450.0)
        assertEquals("90%", overAttempted!!.displayText)
        assertFalse(overAttempted.countsCompatible)

        listOf(null, "", "  ", "-", "—", "N/A", "null", "-1", "101").forEach { bad ->
            assertNull(enricher.normalizeProviderPercentage(bad, expectedUnit = ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO))
        }

        // 6. Different provider periods or unavailable count provenance -> never combine counts
        val unverifiedProv = enricher.normalizeProviderPercentage(
            "0.9", null, ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, 396.0, 450.0, countProvenanceVerified = false
        )
        assertEquals("90%", unverifiedProv!!.displayText)
        assertFalse(unverifiedProv.countsCompatible)

        val diffPeriod = enricher.normalizeProviderPercentage(
            "0.9", null, ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, 396.0, 450.0, percentagePeriod = "FT", countsPeriod = "1H"
        )
        assertEquals("90%", diffPeriod!!.displayText)
        assertFalse(diffPeriod.countsCompatible)

        // 7. Ambiguous unit omits bare <= 1 without % or compatible counts
        assertNull(enricher.normalizeProviderPercentage("0.9", expectedUnit = ProviderPercentageUnit.AMBIGUOUS_UNIT))
        assertNull(enricher.normalizeProviderPercentage("0.9", expectedUnit = ProviderPercentageUnit.AMBIGUOUS_UNIT, completedCount = 10.0, attemptedCount = 100.0))
        val ambigValid = enricher.normalizeProviderPercentage("0.9", expectedUnit = ProviderPercentageUnit.AMBIGUOUS_UNIT, completedCount = 396.0, attemptedCount = 450.0)
        assertEquals("88%", ambigValid!!.displayText)
        assertTrue(ambigValid.countsCompatible)
    }

    @Test
    fun providerJsonNormalization_conflictingCountsSuppressed_roundedCountsCalculated_andPeriodSafety() {
        val match = buildAlKholoodMatch()

        // Disputed ESPN payload: 0.873 vs 396/450 & 0.823 vs 280/350 -> retains 87.3%/82.3%, suppresses conflicting counts
        val espnConflict = enricher.buildCompleteDossier(
            match, MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = buildEspnBoxscoreJson("0.9", "0.8", 0.873, 0.823, includePassCounts = true))
        )
        val poss = espnConflict.stats.first { it.statLabel == "Ball Possession" }
        assertEquals("64.9%", poss.homeValueText)
        assertEquals("35.1%", poss.awayValueText)
        val passConflict = espnConflict.stats.first { it.statLabel == "Pass Accuracy" }
        assertEquals("87.3%", passConflict.homeValueText)
        assertEquals("82.3%", passConflict.awayValueText)
        assertFalse("Conflicting Accurate Passes must be suppressed", espnConflict.stats.any { it.statLabel == "Accurate Passes" })
        assertFalse("Conflicting Total Passes must be suppressed", espnConflict.stats.any { it.statLabel == "Total Passes" })

        // Rounded ESPN displayValue ("0.9"/"0.8") + compatible counts (396/450 = 88%, 280/350 = 80%)
        val espnConsistent = enricher.buildCompleteDossier(
            match, MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = buildEspnBoxscoreJson("0.9", "0.8", null, null, includePassCounts = true))
        )
        val passConsistent = espnConsistent.stats.first { it.statLabel == "Pass Accuracy" }
        assertEquals("88%", passConsistent.homeValueText)
        assertEquals("80%", passConsistent.awayValueText)
        assertTrue(espnConsistent.stats.any { it.statLabel == "Accurate Passes" })
        assertTrue(espnConsistent.stats.any { it.statLabel == "Total Passes" })

        // Mismatched provider periods ("FT" vs "1H") -> never combine counts
        val espnPeriodMismatch = enricher.buildCompleteDossier(
            match, MatchCenterEnricher.LiveDossierRawPayload(
                espnSummaryJson = buildEspnBoxscoreJson("0.9", "0.8", null, null, includePassCounts = true, passPctPeriod = "FT", countsPeriod = "1H")
            )
        )
        val passMismatch = espnPeriodMismatch.stats.first { it.statLabel == "Pass Accuracy" }
        assertEquals("90%", passMismatch.homeValueText)
        assertEquals("80%", passMismatch.awayValueText)
        assertFalse(espnPeriodMismatch.stats.any { it.statLabel == "Accurate Passes" })

        // API-Football compatible counts preserved; TheSportsDB ambiguous bare fractional omitted
        val apifJson = JSONObject(
            """{"statistics":[
              {"team":{"name":"Al Kholood"},"statistics":[{"type":"Ball Possession","value":"64%"},{"type":"Passes %","value":"88%"},{"type":"Passes accurate","value":"396"},{"type":"Total passes","value":"450"}]},
              {"team":{"name":"Al Hazem"},"statistics":[{"type":"Ball Possession","value":"35%"},{"type":"Passes %","value":"80%"},{"type":"Passes accurate","value":"280"},{"type":"Total passes","value":"350"}]}
            ]}"""
        )
        val apifDossier = enricher.buildCompleteDossier(match, MatchCenterEnricher.LiveDossierRawPayload(apiFootballFixtureJson = apifJson))
        assertEquals("88%", apifDossier.stats.first { it.statLabel == "Pass Accuracy" }.homeValueText)
        assertTrue(apifDossier.stats.any { it.statLabel == "Accurate Passes" })

        val tsdbDossier = enricher.buildCompleteDossier(
            match, MatchCenterEnricher.LiveDossierRawPayload(
                tsdbStatsJson = JSONObject("""{"eventstats":[{"strStat":"Ball Possession","intHome":"58","intAway":"42"},{"strStat":"Pass Accuracy","intHome":"0.9","intAway":"0.8"}]}""")
            )
        )
        assertEquals("58%", tsdbDossier.stats.first { it.statLabel == "Ball Possession" }.homeValueText)
        assertFalse(tsdbDossier.stats.any { it.statLabel == "Pass Accuracy" })
    }

    @Test
    fun phonePassingAnalysis_consistentCountsRendered_conflictingCountsSuppressed_andUiA11ySynced() {
        // Direct UI guard: contradictory 87.3%/82.3% + 396/450 & 280/350 suppresses counts & avoids row leakage
        val uiConflictModel = buildPhonePassingAnalysisModel(
            listOf(
                MatchStatComparison("Pass Accuracy", "87.3%", "82.3%", 0.873f, category = "Passes", homeNumericValue = 87.3, awayNumericValue = 82.3, comparisonKind = StatComparisonKind.INDEPENDENT_PERCENTAGE),
                MatchStatComparison("Accurate Passes", "396", "280", 0.585f, category = "Passes", homeNumericValue = 396.0, awayNumericValue = 280.0),
                MatchStatComparison("Total Passes", "450", "350", 0.562f, category = "Passes", homeNumericValue = 450.0, awayNumericValue = 350.0)
            )
        )
        assertEquals("87.3%", uiConflictModel!!.home.percentageText)
        assertEquals(0.873f, uiConflictModel.home.fraction, 0.001f)
        assertNull("Contradictory 396/450 must never show alongside 87.3%", uiConflictModel.home.completedAttemptedLabel)
        assertEquals("82.3%", uiConflictModel.away.percentageText)
        assertEquals(0.823f, uiConflictModel.away.fraction, 0.001f)
        assertNull("Contradictory 280/350 must never show alongside 82.3%", uiConflictModel.away.completedAttemptedLabel)
        assertTrue("Suppressed contradictory counts must not leak as rows", uiConflictModel.remainingItems.isEmpty())

        // Zero attempts / completed > attempted suppressed cleanly in UI model
        val invalidModel = buildPhonePassingAnalysisModel(
            listOf(
                MatchStatComparison("Pass Accuracy", "87.3%", "82.3%", 0.873f, category = "Passes", homeNumericValue = 87.3, awayNumericValue = 82.3, comparisonKind = StatComparisonKind.INDEPENDENT_PERCENTAGE),
                MatchStatComparison("Accurate Passes", "500", "8", 0.98f, category = "Passes", homeNumericValue = 500.0, awayNumericValue = 8.0),
                MatchStatComparison("Total Passes", "450", "0", 1.0f, category = "Passes", homeNumericValue = 450.0, awayNumericValue = 0.0)
            )
        )
        assertNull(invalidModel!!.home.completedAttemptedLabel)
        assertNull(invalidModel.away.completedAttemptedLabel)
        assertTrue(invalidModel.remainingItems.isEmpty())

        // Consistent ESPN dossier ("0.9"/"0.8" + 396/450 & 280/350 -> 88% & 80%) renders synced labels, bars & a11y
        val consistentDossier = enricher.buildCompleteDossier(
            buildAlKholoodMatch(),
            MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = buildEspnBoxscoreJson("0.9", "0.8", null, null, includePassCounts = true))
        )
        val model = buildPhonePassingAnalysisModel(consistentDossier.stats.filter { it.category == "Passes" })!!
        val geom = computePhoneStatBarGeometry(model.passAccuracyStat)
        assertEquals("88%", model.home.percentageText)
        assertEquals(0.88f, model.home.fraction, 0.0001f)
        assertEquals(model.home.fraction, geom.homeFraction, 0.0001f)
        assertEquals("396/450 passes", model.home.completedAttemptedLabel)
        assertEquals("80%", model.away.percentageText)
        assertEquals(0.80f, model.away.fraction, 0.0001f)
        assertEquals(model.away.fraction, geom.awayFraction, 0.0001f)
        assertEquals("280/350 passes", model.away.completedAttemptedLabel)
        assertTrue(model.remainingItems.isEmpty())

        composeTestRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PhoneMatchStatsTabContent(dossier = consistentDossier)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("phone_possession_hero_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("64.9%").assertIsDisplayed()
        composeTestRule.onNodeWithText("35.1%").assertIsDisplayed()

        composeTestRule.onNodeWithTag("stat_cat_chip_passes").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("phone_stats_group_passing").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_passing_home_track")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Pass Accuracy, Al Kholood: 88%, 396/450 passes")))
        composeTestRule.onNodeWithTag("phone_passing_away_track")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Pass Accuracy, Al Hazem: 80%, 280/350 passes")))
        composeTestRule.onNodeWithText("88%").assertIsDisplayed()
        composeTestRule.onNodeWithText("80%").assertIsDisplayed()
        composeTestRule.onNodeWithText("396/450 passes").assertIsDisplayed()
        composeTestRule.onNodeWithText("280/350 passes").assertIsDisplayed()
        composeTestRule.onNodeWithText("0.9%").assertDoesNotExist()
        composeTestRule.onNodeWithText("0.8%").assertDoesNotExist()
        composeTestRule.onNodeWithText("Accurate Passes").assertDoesNotExist()
        composeTestRule.onNodeWithText("Total Passes").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land")
    fun tvSharedNormalization_retainsVerifiedPercentagesAndSuppressesConflictingCounts() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        try {
            val dossier = enricher.buildCompleteDossier(
                buildAlKholoodMatch(),
                MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = buildEspnBoxscoreJson("0.9", "0.8", 0.873, 0.823, includePassCounts = true))
            )
            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(dossier = dossier, isLive = false, onDismiss = {}, onWatchOnMenaChannel = {})
                }
            }
            composeTestRule.onNodeWithTag("match_center_tab_stats").performSemanticsAction(SemanticsActions.OnClick)
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("phone_match_stats_list").assertDoesNotExist()
            composeTestRule.onNodeWithTag("match_stats_category_row").assertExists()
            composeTestRule.onNodeWithText("87.3%").assertExists()
            composeTestRule.onNodeWithText("82.3%").assertExists()
            composeTestRule.onNodeWithText("0.9%").assertDoesNotExist()
            composeTestRule.onNodeWithText("0.8%").assertDoesNotExist()
            composeTestRule.onNodeWithText("Accurate Passes").assertDoesNotExist()
            composeTestRule.onNodeWithText("Total Passes").assertDoesNotExist()
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }
}
