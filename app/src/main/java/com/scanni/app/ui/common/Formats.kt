package com.scanni.app.ui.common

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.scanni.app.R
import com.scanni.app.domain.model.Document
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The language the app's text is shown in, which is not the phone's language when
 * Scanni has no translation for it. Dates must match the words around them.
 */
@Composable
fun appLocale(): Locale {
    val shown = Locale.forLanguageTag(stringResource(R.string.language_tag))
    val phone = LocalConfiguration.current.locales[0]
    return if (phone.language == shown.language) phone else shown
}

/** "14 Dec, 2 pages", with the year only when it is not this one. */
@Composable
fun documentDetail(document: Document): String {
    val locale = appLocale()
    val date = remember(document.createdAt, locale) {
        val day = Instant.ofEpochMilli(document.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
        val skeleton = if (day.year == LocalDate.now().year) "dMMM" else "dMMMyyyy"
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(day)
    }
    val comma = if (locale.language == "ar") "،" else ","
    return "$date$comma " + pluralStringResource(R.plurals.library_page_count, document.pageCount, document.pageCount)
}

private val Match = Regex("<b>(.*?)</b>", RegexOption.DOT_MATCHES_ALL)

/** Search excerpt with its `<b>` parts drawn in [mark]. */
fun markMatches(snippet: String, mark: SpanStyle): AnnotatedString = buildAnnotatedString {
    val text = snippet.replace('\n', ' ')
    var end = 0
    for (match in Match.findAll(text)) {
        append(text.substring(end, match.range.first))
        withStyle(mark) { append(match.groupValues[1]) }
        end = match.range.last + 1
    }
    append(text.substring(end))
}
