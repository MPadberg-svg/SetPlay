package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import org.json.JSONObject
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
class KickoffCanonicalIdentityTest {

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("..", relativePath),
            File(System.getProperty("user.dir") ?: ".", relativePath),
            File(System.getProperty("user.dir") ?: ".", "../$relativePath")
        )
        return candidates.firstOrNull { it.exists() && it.isFile }
            ?: throw AssertionError("Expected repository file not found: $relativePath (cwd=${System.getProperty("user.dir")})")
    }

    private fun sampleMatch(
        matchId: String,
        homeTeam: String,
        awayTeam: String,
        kickoffEpochMs: Long,
        sourceProvider: String,
        homeScore: Int? = null,
        awayScore: Int? = null,
        status: MatchStatus = MatchStatus.UPCOMING
    ): FootballMatch = FootballMatch(
        matchId = matchId,
        tournamentId = "ucl",
        tournamentName = "UEFA Champions League",
        tournamentRegion = "Europe",
        dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today • UTC+0",
        status = status,
        liveMinuteOrBadge = "20:00",
        homeTeamId = "h_$matchId",
        homeTeamName = homeTeam,
        homeTeamBadge = "",
        homeScore = homeScore,
        awayTeamId = "a_$matchId",
        awayTeamName = awayTeam,
        awayTeamBadge = "",
        awayScore = awayScore,
        stadiumName = "Arena",
        cityName = "City",
        beinChannel = "beIN Sports 1 HD",
        beinChannelNumberHint = "1",
        kickoffEpochMs = kickoffEpochMs,
        sourceProvider = sourceProvider
    )

    @Test
    fun t033_ambiguousClubPrefixesNeverFalseMergeInterOrAlHilalOrAlAhly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        FootballRepository.ensureClubAliasDictionaryLoaded(app)

        // Ambiguous-prefix pairs MUST NEVER false-merge
        val distinctClubPairs = listOf(
            "Inter Milan" to "Inter Miami",
            "FC Internazionale Milano" to "Inter Miami CF",
            "Inter" to "Inter Miami CF",
            "Al Hilal Riyadh" to "Al Hilal Omdurman",
            "Al Hilal SFC" to "Al Hilal Sudan",
            "Al Hilal" to "Al Hilal Omdurman",
            "Al Ahly Cairo" to "Al Ahli Jeddah",
            "Al Ahly SC" to "Al Ahli Saudi FC",
            "Real Madrid" to "Real Sociedad",
            "Real Madrid" to "Real Betis",
            "Sporting CP" to "Sporting Gijon",
            "Sporting Lisbon" to "Sporting Braga",
            "Ittihad Tanger" to "Al-Ittihad Jeddah",
            "Olympique Marseille" to "Olympique Lyonnais",
            "Dynamo Kyiv" to "Dynamo Dresden",
            "Club Brugge" to "Club Leon",
            "Al Wahda Mecca" to "Al Wahda Damascus"
        )

        distinctClubPairs.forEach { (clubA, clubB) ->
            assertFalse(
                "Expected distinct clubs NOT to merge: '$clubA' vs '$clubB'",
                FootballRepository.areSameClubNames(clubA, clubB)
            )
            assertFalse(
                "Expected distinct clubs NOT to merge (reversed): '$clubB' vs '$clubA'",
                FootballRepository.areSameClubNames(clubB, clubA)
            )
        }

        // Genuine Arabic/English and official aliases MUST match
        val equivalentClubPairs = listOf(
            "الهلال" to "Al Hilal SFC",
            "الهلال السوداني" to "Al Hilal Omdurman",
            "الرجاء" to "Raja Casablanca",
            "الوداد" to "Wydad AC",
            "نهضة بركان" to "RS Berkane",
            "الجيش الملكي" to "AS FAR",
            "الأهلي" to "Al Ahly Cairo",
            "الأهلي السعودي" to "Al Ahli Jeddah",
            "FC Internazionale Milano" to "Inter Milan",
            "Paris Saint-Germain FC" to "PSG"
        )

        equivalentClubPairs.forEach { (clubA, clubB) ->
            assertTrue(
                "Expected equivalent clubs to match: '$clubA' vs '$clubB'",
                FootballRepository.areSameClubNames(clubA, clubB)
            )
        }
    }

    @Test
    fun t033_sharedAliasAssetLoadsCleanlyAndMatchesPythonAndWorkerKeys() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        FootballRepository.ensureClubAliasDictionaryLoaded(app)

        val assetFile = resolveRepoFile("app/src/main/assets/kickoff_club_aliases.json")
        val assetJson = JSONObject(assetFile.readText(Charsets.UTF_8))

        assertEquals(1, assetJson.getInt("schemaVersion"))
        val ambiguousArray = assetJson.getJSONArray("ambiguousPrefixes")
        val ambiguousSet = (0 until ambiguousArray.length()).map { ambiguousArray.getString(it) }.toSet()
        assertTrue(ambiguousSet.contains("inter"))
        assertTrue(ambiguousSet.contains("al hilal"))
        assertTrue(ambiguousSet.contains("al ahli"))
        assertTrue(ambiguousSet.contains("real"))
        assertTrue(ambiguousSet.contains("sporting"))

        val stripArray = assetJson.getJSONArray("stripTokens")
        assertTrue("stripTokens should be non-empty", stripArray.length() >= 10)

        val aliasesObj = assetJson.getJSONObject("aliases")
        assertTrue("aliases table should contain comprehensive club entries", aliasesObj.length() >= 100)

        // Verify Kotlin normalization matches canonical slugs from the shared JSON asset
        val canonicalChecks = mapOf(
            "Inter" to "inter_milan",
            "FC Internazionale Milano" to "inter_milan",
            "Inter Miami CF" to "inter_miami",
            "Al Hilal SFC" to "al_hilal_ksa",
            "الهلال" to "al_hilal_ksa",
            "Al Hilal Omdurman" to "al_hilal_sudan",
            "Al Ahly Cairo" to "al_ahly_egypt",
            "الأهلي" to "al_ahly_egypt",
            "Al Ahli Jeddah" to "al_ahli_ksa",
            "Raja Casablanca" to "raja_casablanca",
            "الرجاء" to "raja_casablanca",
            "Wydad AC" to "wydad_casablanca",
            "الوداد" to "wydad_casablanca",
            "RS Berkane" to "rs_berkane",
            "AS FAR" to "as_far_rabat",
            "Sporting CP" to "sporting_cp",
            "Sporting Gijon" to "sporting_gijon",
            "PSG" to "paris_saint_germain"
        )

        canonicalChecks.forEach { (rawInput, expectedSlug) ->
            assertEquals(
                "Kotlin normalizeTeamNameForMerge mismatch for '$rawInput'",
                expectedSlug,
                FootballRepository.normalizeTeamNameForMerge(rawInput)
            )
            assertEquals(
                "Kotlin canonicalizeClubMergeName mismatch for '$rawInput'",
                expectedSlug,
                FootballRepository.canonicalizeClubMergeName(rawInput)
            )
        }

        // Verify Python builder loads the shared asset file
        val pythonScript = resolveRepoFile("scripts/build_kickoff_index.py").readText(Charsets.UTF_8)
        assertTrue(
            "build_kickoff_index.py must load app/src/main/assets/kickoff_club_aliases.json",
            pythonScript.contains("kickoff_club_aliases.json")
        )

        // Verify Cloudflare Worker defines aligned canonical slugs
        val workerSource = resolveRepoFile("cloudflare-worker/src/index.ts").readText(Charsets.UTF_8)
        val requiredWorkerSlugs = listOf(
            "\"inter_milan\"",
            "\"inter_miami\"",
            "\"al_hilal_ksa\"",
            "\"al_hilal_sudan\"",
            "\"al_ahly_egypt\"",
            "\"al_ahli_ksa\"",
            "\"raja_casablanca\"",
            "\"wydad_casablanca\"",
            "\"rs_berkane\"",
            "\"as_far_rabat\"",
            "\"sporting_cp\"",
            "\"sporting_gijon\""
        )
        requiredWorkerSlugs.forEach { slugLiteral ->
            assertTrue(
                "Cloudflare Worker missing canonical slug $slugLiteral",
                workerSource.contains(slugLiteral)
            )
        }
    }

    @Test
    fun t033_hashIndexedMergeHandlesLargeMatchDayWithoutDuplicateOrCrossClubMerge() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = FootballRepository(
                context = app,
                favoriteTeamDao = db.favoriteTeamDao(),
                tournamentPreferenceDao = db.tournamentPreferenceDao(),
                streamDao = db.streamDao(),
                injectedSnapshotDao = db.kickoffDaySnapshotDao()
            )

            val baseKickoffMs = 1_796_000_000_000L
            val rawMatches = mutableListOf<FootballMatch>()

            // Pair 0 & Pair 1 share the EXACT same kickoff & opponent to prove Inter Milan != Inter Miami
            rawMatches += sampleMatch("fd_0", "FC Internazionale Milano", "AC Milan", baseKickoffMs, "football_data")
            rawMatches += sampleMatch("espn_0", "Inter Milan", "Milan", baseKickoffMs + 60_000L, "espn_soccer")

            rawMatches += sampleMatch("fd_1", "Inter Miami CF", "AC Milan", baseKickoffMs, "football_data")
            rawMatches += sampleMatch("espn_1", "Inter Miami", "Milan", baseKickoffMs + 60_000L, "espn_soccer")

            // Pair 2 & Pair 3 share the EXACT same kickoff & opponent to prove Al Hilal Riyadh != Al Hilal Omdurman
            rawMatches += sampleMatch("fd_2", "Al Hilal SFC", "Al Nassr FC", baseKickoffMs + 3_600_000L, "football_data")
            rawMatches += sampleMatch("espn_2", "الهلال", "Al Nassr Riyadh", baseKickoffMs + 3_660_000L, "espn_soccer")

            rawMatches += sampleMatch("fd_3", "Al Hilal Omdurman", "Al Nassr FC", baseKickoffMs + 3_600_000L, "football_data")
            rawMatches += sampleMatch("espn_3", "Al Hilal Sudan", "Al Nassr", baseKickoffMs + 3_660_000L, "espn_soccer")

            // Pair 4 & Pair 5 share the EXACT same kickoff & opponent to prove Al Ahly Cairo != Al Ahli Jeddah
            rawMatches += sampleMatch("fd_4", "Al Ahly SC", "Zamalek SC", baseKickoffMs + 7_200_000L, "football_data")
            rawMatches += sampleMatch("espn_4", "الأهلي", "Zamalek", baseKickoffMs + 7_260_000L, "espn_soccer")

            rawMatches += sampleMatch("fd_5", "Al Ahli Saudi FC", "Zamalek SC", baseKickoffMs + 7_200_000L, "football_data")
            rawMatches += sampleMatch("espn_5", "Al Ahli Jeddah", "Zamalek", baseKickoffMs + 7_260_000L, "espn_soccer")

            // 54 additional distinct fixtures duplicated across 2 providers => 60 unique matches, 120 raw rows
            for (i in 6 until 60) {
                val kickoff = baseKickoffMs + (i * 15L * 60_000L)
                rawMatches += sampleMatch(
                    matchId = "fd_$i",
                    homeTeam = "FC OrionClub$i",
                    awayTeam = "SC VegaClub$i",
                    kickoffEpochMs = kickoff,
                    sourceProvider = "football_data"
                )
                rawMatches += sampleMatch(
                    matchId = "espn_$i",
                    homeTeam = "OrionClub$i FC",
                    awayTeam = "VegaClub$i SC",
                    kickoffEpochMs = kickoff + 30_000L,
                    sourceProvider = "espn_soccer"
                )
            }

            assertEquals(120, rawMatches.size)

            val deduplicated = repo.deduplicateMatchesByCanonicalTeams(rawMatches)

            assertEquals(
                "Expected 120 dual-provider records to collapse cleanly to exactly 60 unique fixtures",
                60,
                deduplicated.size
            )

            val survivingHomeSlugs = deduplicated
                .map { FootballRepository.canonicalizeClubMergeName(it.homeTeamName) }
                .toSet()

            assertTrue("Inter Milan must survive distinctly", survivingHomeSlugs.contains("inter_milan"))
            assertTrue("Inter Miami must survive distinctly", survivingHomeSlugs.contains("inter_miami"))
            assertTrue("Al Hilal KSA must survive distinctly", survivingHomeSlugs.contains("al_hilal_ksa"))
            assertTrue("Al Hilal Sudan must survive distinctly", survivingHomeSlugs.contains("al_hilal_sudan"))
            assertTrue("Al Ahly Egypt must survive distinctly", survivingHomeSlugs.contains("al_ahly_egypt"))
            assertTrue("Al Ahli KSA must survive distinctly", survivingHomeSlugs.contains("al_ahli_ksa"))
        } finally {
            db.close()
        }
    }
}
