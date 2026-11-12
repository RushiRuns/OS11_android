package com.os11.app.ui.features.search

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle

/** Where [query] first appears in [text], ignoring case; null for an empty query or no match. */
internal fun matchRange(text: String, query: String): IntRange? {
    val needle = query.trim()
    if (needle.isEmpty()) return null
    val start = text.indexOf(needle, ignoreCase = true)
    return if (start < 0) null else start until start + needle.length
}

/** [text] with the first match of [query] drawn in [emphasis]; the whole text when nothing matches. */
internal fun highlighted(text: String, query: String, emphasis: SpanStyle): AnnotatedString {
    val range = matchRange(text, query) ?: return AnnotatedString(text)
    return buildAnnotatedString {
        append(text.substring(0, range.first))
        withStyle(emphasis) { append(text.substring(range.first, range.last + 1)) }
        append(text.substring(range.last + 1))
    }
}
