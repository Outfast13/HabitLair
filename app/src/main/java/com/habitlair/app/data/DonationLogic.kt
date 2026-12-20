package com.habitlair.app.data

const val WEEK_MS = 7L * 24 * 60 * 60 * 1000

/**
 * Weekly donation banner rules:
 * never when switched off, never in the first 7 days after the first launch,
 * afterwards only when at least 7 days have passed since it was last shown, dismissed or used.
 */
fun donationBannerDue(s: AppSettings, now: Long = System.currentTimeMillis()): Boolean {
    if (s.bannerDisabled) return false
    if (s.firstLaunchAt == 0L) return false
    if (now - s.firstLaunchAt < WEEK_MS) return false
    return s.lastBannerAt == 0L || now - s.lastBannerAt >= WEEK_MS
}
