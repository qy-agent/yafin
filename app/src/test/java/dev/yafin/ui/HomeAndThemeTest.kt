package dev.yafin.ui

import dev.yafin.data.HeroPosterMode
import dev.yafin.data.LibraryItem
import dev.yafin.data.UserData
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeAndThemeTest {
    private fun item(id: String, type: String = "Movie") = LibraryItem(id = id, name = id, type = type)

    @Test fun `season changes exclude stale episodes from rows and playback`() {
        val series = item("series", "Series")
        val previous = item("old", "Episode").copy(seasonId = "s1", userData = UserData(positionTicks = 100_000))
        val current = item("new", "Episode").copy(seasonId = "s2")
        val state = DetailState(item = series, selectedSeason = "s2", episodes = listOf(previous))
        assertNull(playbackTarget(series, state.currentEpisodes()))
        val mixed = state.copy(episodes = listOf(previous, current))
        assertTrue(mixed.copy(episodesLoading = true).currentEpisodes().isEmpty())
        assertEquals(listOf(current), mixed.currentEpisodes())
        assertEquals(current, playbackTarget(series, mixed.currentEpisodes()))
    }

    @Test fun `playback prefers resume then unwatched then first episode`() {
        val series = item("series", "Series")
        val watched = item("watched", "Episode").copy(userData = UserData(played = true))
        val next = item("next", "Episode")
        val resume = item("resume", "Episode").copy(userData = UserData(positionTicks = 100_000))
        assertEquals(resume, playbackTarget(series, listOf(watched, next, resume)))
        assertEquals(next, playbackTarget(series, listOf(watched, next)))
        assertEquals(watched, playbackTarget(series, listOf(watched)))
        assertEquals(next, playbackTarget(next, emptyList()))
    }

    @Test fun `selectHeroPosters returns up to 3 featured items when available`() {
        val featured = listOf(item("f1"), item("f2"), item("f3"), item("f4"))
        val selected = selectHeroPosters(
            featured = featured,
            movies = listOf(item("m1")),
            series = listOf(item("s1", "Series")),
            resume = listOf(item("r1")),
            mode = HeroPosterMode.LATEST,
        )
        assertEquals(listOf("f1", "f2", "f3"), selected.map { it.id })
    }

    @Test fun `selectHeroPosters falls back to latest movies and series when featured is empty`() {
        val selected = selectHeroPosters(
            featured = emptyList(),
            movies = listOf(item("m1"), item("m2")),
            series = listOf(item("s1", "Series"), item("s2", "Series")),
            resume = listOf(item("r1")),
            mode = HeroPosterMode.LATEST,
        )
        assertEquals(listOf("m1", "s1", "m2"), selected.map { it.id })
    }

    @Test fun `selectHeroPosters falls back to distinct random items when featured is empty`() {
        val movies = (1..6).map { item("m$it") }
        val series = (1..4).map { item("s$it", "Series") }
        val selected = selectHeroPosters(
            featured = emptyList(),
            movies = movies,
            series = series,
            resume = listOf(item("m1")),
            mode = HeroPosterMode.RANDOM,
            random = Random(42),
        )
        assertEquals(3, selected.size)
        assertEquals(3, selected.map { it.id }.toSet().size)
    }

    @Test fun `selectHeroPosters deduplicates when fewer than 3 items exist`() {
        val selected = selectHeroPosters(
            featured = listOf(item("m1")),
            movies = listOf(item("m1"), item("m2")),
            series = emptyList(),
            resume = listOf(item("m2")),
            mode = HeroPosterMode.LATEST,
        )
        assertEquals(listOf("m1", "m2"), selected.map { it.id })
    }

    @Test fun `HeroPosterMode fromId falls back to LATEST`() {
        assertEquals(HeroPosterMode.LATEST, HeroPosterMode.fromId("latest"))
        assertEquals(HeroPosterMode.RANDOM, HeroPosterMode.fromId("random"))
        assertEquals(HeroPosterMode.LATEST, HeroPosterMode.fromId("unknown"))
        assertEquals(HeroPosterMode.LATEST, HeroPosterMode.fromId(null))
    }

    @Test fun `ThemeColor provides green default and multiple distinct color palettes`() {
        assertEquals(ThemeColor.GREEN, ThemeColor.fromId(null))
        assertEquals(ThemeColor.GREEN, ThemeColor.fromId("unknown"))
        assertTrue(ThemeColor.entries.size >= 5)

        val lightAccents = ThemeColor.entries.map { it.palette(isDark = false).accent }.toSet()
        val darkAccents = ThemeColor.entries.map { it.palette(isDark = true).accent }.toSet()
        assertEquals(ThemeColor.entries.size, lightAccents.size)
        assertEquals(ThemeColor.entries.size, darkAccents.size)

        ThemeColor.entries.forEach { color ->
            assertEquals(color, ThemeColor.fromId(color.id))
            assertNotEquals(color.palette(isDark = false).ink, color.palette(isDark = true).ink)
            assertEquals(color.darkAccent, color.palette(isDark = false).overlayAccent)
        }
    }
}
