package com.kiktor.v2whitelist.core.subscription.defaults

import com.kiktor.v2whitelist.core.subscription.model.CustomSubData

object DefaultSubscriptions {

    /**
     * Nothing is preloaded in the release build (2026-12-17).
     *
     * The app must only ever talk to the VISORAA backend: paid customers get a personal credential on
     * our own node through /api/v1/servers. The old catalogue of third-party public feeds lives in
     * ThirdPartySubsArchive.kt and is intentionally not referenced here.
     */
    val PREPOPULATED_SUBS: List<CustomSubData> = emptyList()
}
