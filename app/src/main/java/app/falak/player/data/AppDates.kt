package app.falak.player.data

import android.content.Context
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * (11.6) How times and dates are written: in English, as the rest of the app. On a device in another language some of them
 * came in that language (Arabic months, Arabic digits) in the middle of English pages. A device in English keeps its
 * own way (US, UK…); 12 or 24 hours is the device's choice everywhere.
 */
object AppDates {
    /** The device's own English, or plain English when it is in another language. */
    val locale: Locale get() = Locale.getDefault().takeIf { it.language == "en" } ?: Locale.ENGLISH

    private val deviceEnglish: Boolean get() = Locale.getDefault().language == "en"

    /** "9:30 PM" or "21:30". */
    fun time(context: Context): DateFormat = when {
        deviceEnglish -> android.text.format.DateFormat.getTimeFormat(context)
        android.text.format.DateFormat.is24HourFormat(context) -> SimpleDateFormat("HH:mm", Locale.ENGLISH)
        else -> SimpleDateFormat("h:mm a", Locale.ENGLISH)
    }

    /** "Dec 29, 2026". */
    fun date(context: Context): DateFormat =
        if (deviceEnglish) android.text.format.DateFormat.getMediumDateFormat(context) else DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.ENGLISH)
}
