package app.falak.player.screens

import android.os.Bundle
import androidx.lifecycle.ViewModelProvider
import app.falak.player.data.KIDS_PROFILE
import app.falak.player.data.Kind
import app.falak.player.repo
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.FAV_FILTER
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.MainActivity
import app.falak.player.ui.Place
import app.falak.player.ui.SavedPlaces
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 10.9: coming back to where you were (ui/Places.kt). Back is the app's own (the pages' Back handling), so each page's
 * handler is walked too. One test per class (see CLAUDE.md).
 */
abstract class PlacesShots : ScreenshotBase() {
    private fun same(what: String, wanted: Any?, got: Any?) = check(wanted == got) { "$what: wanted $wanted, got $got" }

    /** The device's Back, with the page drawn before and after. */
    private fun back(times: Int = 1) = repeat(times) {
        pause()
        (shownActivity as MainActivity).onBackPressedDispatcher.onBackPressed()
        pause()
    }

    private fun pause() {
        val until = System.currentTimeMillis() + 600
        waitFor { System.currentTimeMillis() > until }
    }

    protected fun walk(vm: LibraryViewModel) {
        val sports = vm.index.groupsOf(Kind.LIVE).getValue("Sports")
        val news = vm.index.live.first { it.name == "Atlas News" }
        // Settings from a group, its pages, and a page it opens: one step back at a time.
        vm.openSection(Section.LIVE)
        vm.openGroup(Section.LIVE, "Sports")
        pause()
        vm.openFromMenu(Screen.SETTINGS)
        vm.settingsPage = SettingsPage.SUBTITLE_STYLE
        pause()
        vm.screen = Screen.RECORDINGS
        pause()
        back()
        same("Back from Recordings", Screen.SETTINGS to SettingsPage.SUBTITLE_STYLE, vm.screen to vm.settingsPage)
        back()
        same("Back to the page it is under", SettingsPage.SOUND, vm.settingsPage)
        back()
        same("Back to the page that is under", SettingsPage.PLAYBACK, vm.settingsPage)
        back()
        same("Back to the list of settings", Screen.SETTINGS to null, vm.screen to vm.settingsPage)
        back()
        same("Back to the group", Triple(Screen.LIBRARY, Section.LIVE, "Sports"), Triple(vm.screen, vm.section, vm.group))

        // The menu and the tabs: each section where it was left; the open one again, its front page.
        vm.openSection(Section.MOVIES)
        same("Films opens on its front page", null, vm.group)
        vm.openSection(Section.LIVE)
        same("Live TV where it was left", "Sports", vm.group)
        vm.openSection(Section.LIVE)
        same("Live TV picked again", null, vm.group)

        // TV: the remote going along the menu opens sections on the way to Settings.
        vm.openGroup(Section.LIVE, "Sports")
        vm.menuFocused(true)
        vm.openSection(Section.MOVIES)
        vm.openSection(Section.SERIES)
        vm.openFromMenu(Screen.SETTINGS)
        vm.menuFocused(false)
        back()
        same("Back past the menu", Section.LIVE to "Sports", vm.section to vm.group)

        // A list keeps its scroll while another page is open.
        vm.openGroup(Section.LIVE, ALL_FILTER)
        pause()
        waitFor { vm.lastListed?.key?.startsWith(vm.listKey(Section.LIVE, ALL_FILTER)) == true }
        val key = vm.lastListed!!.key
        vm.listState(key).requestScrollToItem(4)
        pause()
        val at = vm.listState(key).firstVisibleItemIndex
        check(at > 0) { "The list didn't scroll" }
        vm.screen = Screen.SETTINGS
        back()
        same("The list's scroll", at, vm.listState(key).firstVisibleItemIndex)

        // The remote passes over the cards above on its way up to the menu: the place is the one it had stayed on.
        val (stayed, passed) = vm.index.live.filter { it.group == "Sports" }.take(2)
        vm.noteCard(key, null, stayed.id)
        val until = System.currentTimeMillis() + 1_000
        waitFor { System.currentTimeMillis() > until }
        vm.noteCard(key, null, passed.id)
        vm.menuFocused(true)
        vm.openFromMenu(Screen.SETTINGS)
        vm.menuFocused(false)
        vm.back()
        same("The card stayed on", stayed.id, vm.cardAt(key)?.id)
        pause()

        // A film from a film from an actor's page: back through each.
        vm.openSection(Section.MOVIES)
        val (a, b) = vm.index.movies.take(2)
        vm.openDetails(a)
        pause()
        vm.openPerson("Someone")
        vm.openDetails(b)
        vm.openDetails(a)
        pause()
        back()
        same("Back to the second film", b.id, vm.details?.id)
        back()
        same("Back to the actor", Screen.PERSON, vm.screen)
        back()
        same("Back to the first film", Screen.DETAILS to a.id, vm.screen to vm.details?.id)
        back()
        same("Back to Films", Screen.LIBRARY to Section.MOVIES, vm.screen to vm.section)

        // A list opened from More, and from a row of Home: back there.
        vm.openFromMenu(Screen.MORE)
        pause()
        vm.openListOver(Section.FAVORITES, null)
        pause()
        same("Favorites from More", Screen.LIBRARY to Section.FAVORITES, vm.screen to vm.section)
        back()
        same("Back to More", Screen.MORE, vm.screen)
        // Updating the playlist from there stays there.
        vm.open(vm.playlist!!, refresh = true)
        same("Update playlist from More", Screen.MORE, vm.screen)
        waitFor { !vm.loading }
        back()
        same("Back from More", Screen.LIBRARY to Section.MOVIES, vm.screen to vm.section)
        vm.openSection(Section.HOME)
        vm.openListOver(Section.MOVIES, ALL_FILTER)
        pause()
        back()
        same("Back from See all", Section.HOME to null, vm.section to vm.group)

        // Watching from Favorites and zapping: Favorites stays; from a group, the group zapped into.
        vm.openSection(Section.LIVE)
        vm.openGroup(Section.LIVE, FAV_FILTER)
        pause()
        shownActivity!!.repo.lastPlayedId = news.id
        vm.onReturnFromPlayer()
        same("Favorites after watching", FAV_FILTER, vm.group)
        vm.openGroup(Section.LIVE, "Music")
        pause()
        shownActivity!!.repo.lastPlayedId = sports.first().id
        vm.onReturnFromPlayer()
        same("The group zapped into", "Sports", vm.group)
        pause()

        // The guide after a films group isn't empty, and keeps the group picked in it.
        vm.openSection(Section.MOVIES)
        vm.openGroup(Section.MOVIES, "Drama")
        vm.screen = Screen.GUIDE
        pause()
        same("The guide's group after a films group", null, vm.guideGroup)
        vm.guideGroup = "Music"
        back()
        same("Back to the films group", Section.MOVIES to "Drama", vm.section to vm.group)
        vm.screen = Screen.GUIDE
        pause()
        same("The guide opened again", "Music", vm.guideGroup)
        // From the player, Back returns to it.
        back()
        vm.navigate("SETTINGS")
        vm.backToPlayer = 3
        vm.screen = Screen.RECORDINGS
        back()
        same("Inside a visit from the player", Screen.SETTINGS to null, vm.screen to vm.resumePlayerAt)

        // Android closes the app on that page: it opens there again; an hour later it starts afresh.
        vm.backToPlayer = null
        vm.settingsPage = SettingsPage.PLAYBACK
        val kept = Bundle().apply { putBundle("places", vm.savePlaces()) }
        val again = ViewModelProvider(Robolectric.buildActivity(MainActivity::class.java).setup(kept).get())[LibraryViewModel::class.java]
        check(again !== vm)
        same("Closed by Android", Screen.SETTINGS to SettingsPage.PLAYBACK, again.screen to again.settingsPage)
        again.settingsPage = null
        again.back()
        same("Back after that", Triple(Screen.LIBRARY, Section.MOVIES, "Drama"), Triple(again.screen, again.section, again.group))
        kept.getBundle("places")!!.putLong("at", System.currentTimeMillis() - 3_600_000L)
        val late = ViewModelProvider(Robolectric.buildActivity(MainActivity::class.java).setup(kept).get())[LibraryViewModel::class.java]
        same("An hour later", Screen.LIBRARY to null, late.screen to late.group)

        // (11.3) A film's page isn't opened again once its group needs the PIN.
        val film = vm.index.movies.first()
        val page = SavedPlaces.pack(Place(Screen.DETAILS, 5L, film = film))
        same("A film's page kept", film.id, SavedPlaces.unpack(page, vm.index, emptySet())?.film?.id)
        same("Its group locked", null, SavedPlaces.unpack(page, vm.index, setOf(film.group)))
        // Another profile: the PIN given before doesn't count, and Kids doesn't start on a grown-up's page.
        vm.openDetails(film)
        vm.unlocked = true
        vm.chooseProfile(KIDS_PROFILE)
        same("Kids from a film's page", Screen.LIBRARY to false, vm.screen to vm.unlocked)
        vm.openPerson("Someone")
        same("No actors' pages for Kids", Screen.LIBRARY, vm.screen)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhonePlacesScreens : PlacesShots() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phonePlaces() = mainScreens("phone", watching = true) { vm, _ -> walk(vm) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPlacesScreens : PlacesShots() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvPlaces() = mainScreens("tv", watching = true) { vm, _ -> walk(vm) }
}
