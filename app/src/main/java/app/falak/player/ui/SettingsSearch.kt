package app.falak.player.ui

/**
 * (10.7, the owner OK'd the picture) The search box in a phone's Settings: every setting by its name, the words people
 * use for it (in English and Arabic) and its page. Picking one opens its page with the setting lit, as a
 * "Settings → …" hint does.
 *
 * Keep it in step with SettingsScreen: SettingsSearchTest reads the settings' names there and fails for one missing here.
 */
object SettingsSearch {
    /** Where a setting exists. */
    enum class On { ALL, PHONE, TV }

    class Entry(
        /** Its name as SettingsScreen writes it. */
        val title: String,
        val page: SettingsPage,
        /** Other words for it. */
        val words: String = "",
        val on: On = On.ALL,
        /** The setting that brings it (it isn't on the page until that is set). */
        val after: String? = null,
        /** The page itself, not a setting on it. */
        val wholePage: Boolean = false,
    )

    private fun page(p: SettingsPage, words: String) = Entry(p.title, p, words, wholePage = true)

    val ALL: List<Entry> = listOf(
        page(SettingsPage.APPEARANCE, "appearance design شكل مظهر"),
        Entry("Theme", SettingsPage.APPEARANCE, "dark light night mode automatic sun داكن فاتح ثيم"),
        Entry("Colour", SettingsPage.APPEARANCE, "color accent orange لون"),
        Entry("Look", SettingsPage.APPEARANCE, "cinema classic grid glass layout style شكل لوك"),
        Entry("Windows", SettingsPage.APPEARANCE, "glass transparent transparency see-through calm clear شفاف شفافية النوافذ"),
        Entry("See-through lists", SettingsPage.APPEARANCE, "glass transparent transparency شفاف شفافية", On.TV, after = "Look"),
        Entry("Arrange tab bar", SettingsPage.APPEARANCE, "bottom bar menu buttons icons order شريط ازرار ترتيب", On.PHONE),
        Entry("Arrange the menu", SettingsPage.APPEARANCE, "top menu order قائمة ترتيب", On.TV),
        Entry("Screen", SettingsPage.APPEARANCE, "tv layout phone tablet شاشة تلفزيون"),
        Entry("Home rows", SettingsPage.APPEARANCE, "home page order hide rows الرئيسية صفوف"),
        Entry("Ambient screen", SettingsPage.APPEARANCE, "screensaver slideshow clock idle شاشة التوقف"),
        Entry("Playlist", SettingsPage.APPEARANCE, "start opens first which playlist ask"),
        Entry("Start with the last channel", SettingsPage.APPEARANCE, "open start resume channel اخر قناة"),
        Entry("Open on", SettingsPage.APPEARANCE, "start page home live tv"),
        Entry("Open when the TV starts", SettingsPage.APPEARANCE, "boot autostart", On.TV),
        Entry("Allow “Display over other apps”", SettingsPage.APPEARANCE, "boot overlay permission", On.TV, after = "Open when the TV starts"),

        page(SettingsPage.PLAYBACK, "video playback مشغل بلاير"),
        Entry("Video player", SettingsPage.PLAYBACK, "exoplayer vlc engine decoder hardware software external مشغل"),
        Entry("Picture size", SettingsPage.PLAYBACK, "aspect ratio fit fill zoom stretch حجم الصورة"),
        Entry("Match frame rate", SettingsPage.PLAYBACK, "hz refresh judder 50 60", On.TV),
        Entry("Play the next episode automatically", SettingsPage.PLAYBACK, "autoplay series حلقة التالية"),
        Entry("What the player shows", SettingsPage.PLAYBACK, "clock banner information info quality time"),
        Entry("Ask “Still watching?”", SettingsPage.PLAYBACK, "sleep idle stop"),
        Entry("Skip intro and credits buttons", SettingsPage.PLAYBACK, "opening recap تخطي مقدمة"),
        Entry("Mini player", SettingsPage.PLAYBACK, "small corner window مشغل صغير"),
        Entry("Live preview", SettingsPage.PLAYBACK, "small picture list", On.TV),
        Entry("Listen mode", SettingsPage.PLAYBACK, "background audio screen off radio خلفية", On.PHONE),
        Entry("Player buttons", SettingsPage.PLAYBACK, "hide show remove controls ازرار المشغل البلاير"),
        Entry("Ask before torrents use mobile data", SettingsPage.PLAYBACK, "4g 5g data بيانات تورنت"),
        Entry("Default buttons", SettingsPage.PLAYER_BUTTONS, "reset"),

        page(SettingsPage.CONNECTION, "network problem نت اتصال"),
        Entry("Check the connection", SettingsPage.CONNECTION, "speed test internet slow buffering stutter سرعة تقطيع"),
        Entry("Blocked server names", SettingsPage.CONNECTION, "dns vpn block private حجب"),
        Entry("Larger buffer", SettingsPage.CONNECTION, "buffering slow stutter freeze تقطيع"),
        Entry("Smooth interlaced channels", SettingsPage.CONNECTION, "deinterlace 1080i lines"),
        Entry("Prefer HLS for Xtream live TV", SettingsPage.CONNECTION, "m3u8 ts freeze"),

        page(SettingsPage.SOUND, "audio captions صوت ترجمة"),
        Entry("Sound timing", SettingsPage.SOUND, "audio delay sync lip late early تأخير الصوت"),
        Entry("Even out volume between channels", SettingsPage.SOUND, "loud quiet level صوت عالي"),
        Entry("Night sound", SettingsPage.SOUND, "voices dialogue loud ليل"),
        Entry("Preferred audio language", SettingsPage.SOUND, "track dub لغة الصوت"),
        Entry("Software audio decoding", SettingsPage.SOUND, "ac3 dts dolby no sound"),
        Entry("Show subtitles automatically", SettingsPage.SOUND, "captions cc on ترجمة"),
        Entry("Subtitle language", SettingsPage.SOUND, "captions arabic لغة الترجمة", after = "Show subtitles automatically"),
        Entry("Same subtitles and audio on all channels", SettingsPage.SOUND, "remember always language captions track ترجمة لغة كل القنوات"),
        Entry("Same subtitles and audio on all films and series", SettingsPage.SOUND, "remember always language captions track movies ترجمة لغة كل الأفلام المسلسلات"),
        Entry("Subtitle style", SettingsPage.SOUND, "captions size color font شكل الترجمة"),
        Entry("Online subtitles (OpenSubtitles.com)", SettingsPage.SOUND, "download captions find ترجمة"),
        Entry("Auto captions (English · beta)", SettingsPage.SOUND, "speech live captions subtitles"),
        Entry("Size", SettingsPage.SUBTITLE_STYLE, "subtitles font big small حجم الترجمة"),
        Entry("Text color", SettingsPage.SUBTITLE_STYLE, "subtitles yellow white colour لون الترجمة"),
        Entry("Background", SettingsPage.SUBTITLE_STYLE, "subtitles box outline"),
        Entry("Position", SettingsPage.SUBTITLE_STYLE, "auto captions subtitles top raised"),
        Entry("Lines", SettingsPage.SUBTITLE_STYLE, "auto captions subtitles"),
        Entry("In time with the speech", SettingsPage.SUBTITLE_STYLE, "auto captions sync"),

        page(SettingsPage.PLAYLISTS, "epg channel list قنوات دليل"),
        Entry("Clean channel names", SettingsPage.PLAYLISTS, "tidy prefix fhd اسماء القنوات"),
        Entry("Merge duplicate channels", SettingsPage.PLAYLISTS, "same quality backup مكرر"),
        Entry("Group folders", SettingsPage.PLAYLISTS, "groups country مجموعات"),
        Entry("Hide channels that don't work", SettingsPage.PLAYLISTS, "dead broken offline لا تعمل"),
        Entry("Show & hide groups", SettingsPage.PLAYLISTS, "hidden categories live films اخفاء مجموعات"),
        Entry("Subscription", SettingsPage.PLAYLISTS, "account expiry end date connections اشتراك"),
        Entry("Service report", SettingsPage.PLAYLISTS, "provider quality buffering"),
        Entry("Refresh playlist automatically", SettingsPage.PLAYLISTS, "update reload تحديث"),
        Entry("Tell me what's new", SettingsPage.PLAYLISTS, "notifications new films اشعارات"),
        Entry("Add an add-on", SettingsPage.ADDONS, "stremio torrentio اضافة"),
        Entry("Guide sources", SettingsPage.PLAYLISTS, "epg xmltv programmes دليل البرامج"),
        Entry("Add free guides by themselves", SettingsPage.PLAYLISTS, "epg automatic دليل"),
        Entry("Guide time correction", SettingsPage.PLAYLISTS, "epg shift hour wrong وقت الدليل"),

        page(SettingsPage.RECORDINGS, "dvr record تسجيل تذكير"),
        Entry("Pause & rewind live TV", SettingsPage.RECORDINGS, "timeshift buffer ايقاف مؤقت"),
        Entry("How far back", SettingsPage.RECORDINGS, "timeshift rewind minutes", after = "Pause & rewind live TV"),
        Entry("Recordings", SettingsPage.RECORDINGS, "record saved planned تسجيلات"),
        Entry("Save recordings to", SettingsPage.RECORDINGS, "usb folder storage memory card مكان"),
        Entry("Delete old recordings", SettingsPage.RECORDINGS, "clean storage space auto remove days حذف القديم تسجيلات مساحة"),
        Entry("Start early, end late", SettingsPage.RECORDINGS, "record minutes padding"),
        Entry("Allow alarms & reminders", SettingsPage.RECORDINGS, "permission on time"),
        Entry("Reminders & alerts", SettingsPage.RECORDINGS, "alert words match تذكير تنبيه"),
        Entry("Prayer times", SettingsPage.RECORDINGS, "azan adhan salah اذان صلاة"),
        // (On the Prayer times page; only where the time zone has other cities.)
        Entry("City", SettingsPage.RECORDINGS, "prayer times iftar maghrib jeddah makkah alexandria مدينة مواقيت الصلاة"),
        Entry("Switch to the channel when it starts", SettingsPage.REMINDERS, "reminder automatic تذكير"),

        page(SettingsPage.FAMILY, "kids pin users اطفال رقم سري"),
        Entry("Profiles", SettingsPage.FAMILY, "users people picture avatar ملفات"),
        Entry("Set a PIN", SettingsPage.FAMILY, "lock password code adult رقم سري قفل"),
        Entry("Locked groups", SettingsPage.FAMILY, "adult pin parental قفل", after = "Set a PIN"),
        Entry("Kids mode", SettingsPage.FAMILY, "children child safe اطفال"),
        Entry("Groups for kids", SettingsPage.FAMILY, "children اطفال", after = "Kids mode"),
        Entry("Watching time a day", SettingsPage.FAMILY, "kids limit screen time اطفال وقت", after = "Kids mode"),
        Entry("Bedtime", SettingsPage.FAMILY, "kids sleep night اطفال نوم", after = "Kids mode"),

        page(SettingsPage.DEVICES, "sync link phone tv ربط اجهزة"),
        Entry("Save a backup file", SettingsPage.DEVICES, "export نسخة احتياطية"),
        Entry("Restore from a backup file", SettingsPage.DEVICES, "import استعادة"),
        Entry("Your devices", SettingsPage.DEVICES, "link wifi phone tv ربط"),
        Entry("Sync with my devices", SettingsPage.DEVICES, "link wifi share مزامنة"),
        Entry("Phone remote", SettingsPage.DEVICES, "control tv ريموت"),
        Entry("Remote buttons", SettingsPage.DEVICES, "keys jobs colour long press ازرار الريموت", On.TV),

        page(SettingsPage.MY_PLAYLISTS, "add edit remove xtream m3u portal login بلاي ليست"),
        page(SettingsPage.ADDONS, "stremio اضافات"),

        page(SettingsPage.ABOUT, "version update troubleshooting problem مساعدة مشكلة"),
        Entry("A channel stops or won't open", SettingsPage.ABOUT, "freeze stutter buffering slow connection network تقطيع لا تعمل"),
        Entry("No sound", SettingsPage.ABOUT, "silent audio dolby مفيش صوت"),
        Entry("Black picture or green lines", SettingsPage.ABOUT, "screen video colours شاشة سوداء"),
        Entry("The TV guide is wrong or empty", SettingsPage.ABOUT, "epg programmes دليل البرامج غلط"),
        Entry("Sound or subtitles out of step", SettingsPage.ABOUT, "delay sync late تأخير"),
        Entry("Check for updates", SettingsPage.ABOUT, "new version download تحديث"),
        Entry("Show the guide again", SettingsPage.ABOUT, "tour help شرح"),
        Entry("What changed in this version", SettingsPage.ABOUT, "news changelog الجديد"),
        Entry("What's new", SettingsPage.ABOUT, "new channels films series الجديد"),
        Entry("Privacy policy", SettingsPage.ABOUT, "data خصوصية"),
    )

    /** (11.3) What this device has now: settings that aren't on their page without it aren't found. */
    class Here(
        /** A playlist is open. */
        val playlist: Boolean,
        /** Its account can be read (Xtream or a portal). */
        val account: Boolean,
        /** Android doesn't let the app wake on time yet. */
        val alarmsOff: Boolean,
        /** A phone, not a tablet. */
        val phone: Boolean,
        /** The version that updates itself. */
        val updates: Boolean,
        val kids: Boolean,
    )

    private val OF_A_PLAYLIST = setOf(
        "Show & hide groups", "Subscription", "Service report", "Guide sources", "Add free guides by themselves",
        "Guide time correction", "Locked groups", "Kids mode", "Groups for kids", "Watching time a day", "Bedtime",
    )

    fun there(e: Entry, here: Here): Boolean = e.wholePage || (
        (here.playlist || e.title !in OF_A_PLAYLIST) && when (e.title) {
            "Subscription" -> here.account
            "Allow alarms & reminders" -> here.alarmsOff
            "Arrange tab bar" -> here.phone
            "Check for updates" -> here.updates
            "What's new" -> !here.kids
            else -> true
        }
    )

    /** Letters the way they are searched: small, one alef, one ya, one ha, no accents of Arabic. */
    fun plain(text: String): String = buildString {
        for (c in text.lowercase()) when (c) {
            'أ', 'إ', 'آ' -> append('ا')
            'ى' -> append('ي')
            'ة' -> append('ه')
            in '\u064B'..'\u0652' -> Unit
            else -> append(c)
        }
    }

    /** The settings [typed] finds (every word of it): names that have it first, then the other words. */
    fun find(typed: String, tv: Boolean, shown: (Entry) -> Boolean = { true }): List<Entry> {
        val words = plain(typed).split(' ', '\t').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val here = ALL.filter { (it.on == On.ALL || (it.on == On.TV) == tv) && shown(it) }
        fun rank(e: Entry): Int? {
            val name = plain(e.title)
            val rest = plain(e.words)
            return when {
                name.startsWith(words.joinToString(" ")) -> 0
                words.all { w -> name.split(' ').any { it.startsWith(w) } } -> 1
                words.all { it in name } -> 2
                words.all { w -> w in name || rest.split(' ').any { it.startsWith(w) } } -> 3
                else -> null
            }
        }
        return here.mapNotNull { e -> rank(e)?.let { it to e } }.sortedBy { it.first }.map { it.second }
    }
}
