"""Lines in the log for livetime.sh, in any version from 10.9 on: a channel opened, ready, its first picture."""
import sys
B = sys.argv[1] + "/app/src/"
def sub(f, a, b):
    s = open(B + f).read()
    assert a in s, (f, a)
    open(B + f, "w").write(s.replace(a, b, 1))
L = 'android.util.Log.i("FalakLive", "%s")'
sub("main/java/app/falak/player/ui/PlayerPlayback.kt",
    "internal fun PlayerActivity.playCurrent(showInfo: Boolean, overrideUrl: String? = null) {\n    val ch = queue.getOrNull(index) ?: return\n",
    "internal fun PlayerActivity.playCurrent(showInfo: Boolean, overrideUrl: String? = null) {\n    val ch = queue.getOrNull(index) ?: return\n    " + L % "open" + "\n")
sub("main/java/app/falak/player/ui/PlayerActivity.kt", "        override fun onRenderedFirstFrame() {\n", "        override fun onRenderedFirstFrame() {\n            " + L % "frame" + "\n")
sub("main/java/app/falak/player/ui/PlayerActivity.kt", "            if (playbackState == Player.STATE_READY) {\n", "            if (playbackState == Player.STATE_READY) {\n                " + L % "ready" + "\n")
sub("bench/java/app/falak/player/BenchSeedActivity.kt", '.let { if (intent.hasExtra("tidy"))',
    '.let { if (intent.hasExtra("buffer")) it.copy(liveBuffer = intent.getStringExtra("buffer").orEmpty()) else it }\n                .let { if (intent.hasExtra("tidy"))')
