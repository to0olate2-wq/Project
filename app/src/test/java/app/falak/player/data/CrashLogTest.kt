package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {
    // The crash part of an Android 11 system log as `logcat -d -b crash -v threadtime` prints it: an older
    // crash of another process, then ours (pid 790), with the line from the crashing process itself.
    private val log = """
--------- beginning of crash
12-01 21:02:11.001  5001  5001 F DEBUG   : *** *** *** *** *** *** *** *** *** *** *** *** *** *** *** ***
12-01 21:02:11.001  5001  5001 F DEBUG   : Build fingerprint: 'Formuler/z11promax/z11promax:11/RP1A/1:user/release-keys'
12-01 21:02:11.001  5001  5001 F DEBUG   : pid: 333, tid: 340, name: Binder:333_2  >>> com.other.app <<<
12-01 21:02:11.001  5001  5001 F DEBUG   : signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0
12-01 21:02:11.002  5001  5001 F DEBUG   :       #00 pc 0001a2b4  /system/lib/libother.so (thing+12)
12-01 22:26:05.100   790   812 F libc    : Fatal signal 6 (SIGABRT), code -1 (SI_QUEUE) in tid 812 (ExoPlayer:Playb), pid 790 (app.falak.player)
12-01 22:26:05.300  5120  5120 F DEBUG   : *** *** *** *** *** *** *** *** *** *** *** *** *** *** *** ***
12-01 22:26:05.300  5120  5120 F DEBUG   : Build fingerprint: 'Formuler/z11promax/z11promax:11/RP1A/1:user/release-keys'
12-01 22:26:05.300  5120  5120 F DEBUG   : Revision: '0'
12-01 22:26:05.300  5120  5120 F DEBUG   : ABI: 'arm'
12-01 22:26:05.300  5120  5120 F DEBUG   : Timestamp: 2026-12-01 22:26:05+0400
12-01 22:26:05.300  5120  5120 F DEBUG   : pid: 790, tid: 812, name: ExoPlayer:Playb  >>> app.falak.player <<<
12-01 22:26:05.300  5120  5120 F DEBUG   : uid: 10123
12-01 22:26:05.300  5120  5120 F DEBUG   : signal 6 (SIGABRT), code -1 (SI_QUEUE), fault addr --------
12-01 22:26:05.300  5120  5120 F DEBUG   : Abort message: 'OMX decoder error 0x80001001'
12-01 22:26:05.301  5120  5120 F DEBUG   :     r0  00000000  r1  0000032c  r2  00000006  r3  b2f7e8a8
12-01 22:26:05.301  5120  5120 F DEBUG   : backtrace:
12-01 22:26:05.301  5120  5120 F DEBUG   :       #00 pc 0004e6c0  /apex/com.android.runtime/lib/bionic/libc.so (abort+160) (BuildId: 1a2b)
12-01 22:26:05.301  5120  5120 F DEBUG   :       #01 pc 00012345  /system/lib/libstagefright_omx.so (OMXNodeInstance::onEvent+44)
12-01 22:26:05.301  5120  5120 F DEBUG   :       #02 pc 00067890  /system/lib/libmedia_jni.so
12-01 22:26:06.000  1000  1000 E AndroidRuntime: FATAL EXCEPTION: main
""".trimStart()

    @Test
    fun picksTheCrashOfThatProcess() {
        val got = CrashLog.pick(log, 790)!!
        val lines = got.lines()
        assertTrue(lines.first().startsWith("Fatal signal 6 (SIGABRT)"))
        assertTrue("pid: 790, tid: 812, name: ExoPlayer:Playb  >>> app.falak.player <<<" in lines)
        assertTrue(lines.any { it.startsWith("signal 6 (SIGABRT)") })
        assertTrue("Abort message: 'OMX decoder error 0x80001001'" in lines)
        assertTrue(lines.any { it.startsWith("#01 pc 00012345  /system/lib/libstagefright_omx.so") })
        assertEquals(3, lines.count { it.startsWith("#") })
        assertTrue("#00 pc 0004e6c0  /apex/com.android.runtime/lib/bionic/libc.so (abort+160)" in lines)
        // Not the other app's crash, not the registers.
        assertFalse(got.contains("libother.so"))
        assertFalse(got.contains("r0  00000000"))
    }

    @Test
    fun nothingForAnotherProcess() {
        assertNull(CrashLog.pick(log, 791))
        assertNull(CrashLog.pick("", 790))
        assertNull(CrashLog.pick(log, 0))
    }

    @Test
    fun theOtherCrashToo() {
        val got = CrashLog.pick(log, 333)!!
        assertTrue(got.contains("libother.so (thing+12)"))
        assertFalse(got.contains("app.falak.player"))
    }

    /** 11.3: the system log is read as the report is sent, in the place kept for it. */
    @Test
    fun theLogIsPutInItsPlace() {
        assertEquals("A report", ExitReasons.withLog("A report"))
        val got = ExitReasons.withLog("Memory then: 5 MB\n\n{system log of 790}\nLast steps:\nopened Live")
        assertTrue(got, got.startsWith("Memory then: 5 MB\n\nCrash details") && got.endsWith("\nLast steps:\nopened Live") && "{system log" !in got)
    }
}
