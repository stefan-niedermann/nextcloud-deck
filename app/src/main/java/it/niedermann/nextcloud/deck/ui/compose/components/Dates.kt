package it.niedermann.nextcloud.deck.ui.compose.components

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.ui.compose.theme.Tone
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The relation of a due date to today, used for wording and colour.
 */
enum class Due { OVERDUE, TODAY, SOON, LATER, DONE }

fun dueOf(dueDate: Instant?, done: Instant?, now: Instant = Instant.now()): Due? = when {
    done != null -> Due.DONE
    dueDate == null -> null
    dueDate.isBefore(now) -> Due.OVERDUE
    else -> {
        val days = ChronoUnit.DAYS.between(LocalDate.now(), dueDate.atZone(ZoneId.systemDefault()).toLocalDate())
        when {
            days <= 0L -> Due.TODAY
            days <= 2L -> Due.SOON
            else -> Due.LATER
        }
    }
}

@Composable
fun Due.color(): Color = when (this) {
    Due.OVERDUE -> Tone.danger
    Due.TODAY -> Tone.warning
    Due.DONE -> Tone.success
    Due.SOON, Due.LATER -> Tone.neutral
}

/**
 * A short, relative day: "Today", "Tomorrow", "Yesterday", the weekday within the next days, otherwise the date.
 * The time is appended if it is not midnight.
 */
fun dayLabel(context: Context, instant: Instant, withTime: Boolean = true): String {
    val zoned = instant.atZone(ZoneId.systemDefault())
    val date = zoned.toLocalDate()
    val today = LocalDate.now()
    val locale = Locale.getDefault()
    val day = when (ChronoUnit.DAYS.between(today, date)) {
        0L -> context.getString(R.string.filter_today)
        1L -> context.getString(R.string.filter_tomorrow)
        -1L -> context.getString(R.string.date_yesterday)
        in 2L..6L -> date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
        else -> if (date.year == today.year) {
            DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale).format(date)
        } else {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)
        }
    }
    val time = zoned.toLocalTime()
    return if (withTime && time != LocalTime.MIDNIGHT) {
        day + ", " + DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(time)
    } else {
        day
    }
}
