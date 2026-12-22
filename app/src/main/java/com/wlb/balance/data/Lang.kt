package com.wlb.balance.data

import java.util.Locale

/** The app speaks English and Hebrew, following the language chosen for the app or the phone. */
val isHebrew: Boolean get() = Locale.getDefault().language.let { it == "he" || it == "iw" }

fun tr(en: String, he: String): String = if (isHebrew) he else en

/** Keeps times, ranges and signed numbers reading left to right inside Hebrew text. */
fun ltr(text: String): String = "\u2066$text\u2069"
